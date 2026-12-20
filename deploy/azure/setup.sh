#!/usr/bin/env bash
# =====================================================================================================
# Mahilo-Scala → Azure Container Apps: setup MỘT LẦN, chạy trong Azure Cloud Shell (Bash).
#
#   curl -fsSL https://raw.githubusercontent.com/Buithienphuoc/minor-thesis-mahilo/<commit-sha>/deploy/azure/setup.sh -o setup-mahilo.sh
#   bash setup-mahilo.sh
#
# Script dùng lại hạ tầng có sẵn trong rg-service-scheduler (environment scheduler-env, registry, Ollama của
# portfolio) và chỉ tạo thêm:
#   - Container App   mahilo-web          (external, 1 replica, 0.5 vCPU / 1 GiB)
#   - Managed identity mahilo-github      (GitHub Actions đăng nhập Azure qua OIDC, quyền hẹp)
#   - (tuỳ chọn, WITH_PYDANTICAI=true) Container App mahilo-pydanticai (internal, cổng 8001)
#
# Chạy lại bao nhiêu lần cũng được (idempotent): lần sau chỉ cập nhật secret, biến môi trường và quyền.
# Secret sinh ra (admin token, secret key) lưu ở ~/.mahilo-azure.env, lần sau dùng lại.
#
# ---- Profile LLM (mặc định): Ollama + Gemini, nhiều agent ----
#   MAHILO_EXAMPLE=all: dispatcher/plumber, SalesAgent/MarketingAgent/ProductAgent, dev team (4), hội đồng nghiên cứu (7)
#   - LLM chung = Ollama dùng chung với portfolio (http://portfolio-ollama/v1, qwen2.5:1.5b): dispatcher, plumber,
#     mold_specialist, SalesAgent, MarketingAgent, ProductAgent.
#   - Dev team và hội đồng nghiên cứu (và hội đồng novelty nếu đổi MAHILO_EXAMPLE=novelty) = Gemini gói miễn phí,
#     mỗi thành viên một model để chia quota, có model dự phòng khi hết quota ngày.
#   Cần GEMINI_API_KEY (key miễn phí ở https://aistudio.google.com/apikey). Script hỏi nếu chưa đặt; bỏ trống thì
#   mọi agent chạy bằng Ollama. Key được lưu làm SECRET của Container App, không ghi vào file nào.
#
# Biến tuỳ chỉnh khi chạy (vd `MAHILO_EXAMPLE=novelty bash setup-mahilo.sh`):
#   RG, CAE, APP, IDENTITY, MAHILO_EXAMPLE, OLLAMA_URL, OLLAMA_MODEL, GEMINI_API_KEY, WITH_PYDANTICAI, GITHUB_REPO
#
# ---- Xoá riêng Mahilo (KHÔNG đụng app khác trong resource group) ----
#   az containerapp delete -g rg-service-scheduler -n mahilo-web --yes
#   az containerapp delete -g rg-service-scheduler -n mahilo-pydanticai --yes   # nếu có
#   az identity delete     -g rg-service-scheduler -n mahilo-github
# =====================================================================================================
set -euo pipefail

RG="${RG:-rg-service-scheduler}"
CAE="${CAE:-scheduler-env}"
APP="${APP:-mahilo-web}"
PY_APP="${PY_APP:-mahilo-pydanticai}"
IDENTITY="${IDENTITY:-mahilo-github}"
GITHUB_REPO="${GITHUB_REPO:-Buithienphuoc/minor-thesis-mahilo}"
WITH_PYDANTICAI="${WITH_PYDANTICAI:-false}"
MAHILO_EXAMPLE="${MAHILO_EXAMPLE:-all}"
OLLAMA_URL="${OLLAMA_URL:-http://portfolio-ollama/v1}"
OLLAMA_MODEL="${OLLAMA_MODEL:-qwen2.5:1.5b}"
STATE_FILE="${STATE_FILE:-$HOME/.mahilo-azure.env}"

log()  { printf '\n\033[1;36m==> %s\033[0m\n' "$*"; }
warn() { printf '\033[1;33m!! %s\033[0m\n' "$*"; }

az extension add --name containerapp --upgrade --only-show-errors -y >/dev/null 2>&1 || true

# ---------- 1. Hạ tầng có sẵn ----------
log "Kiểm tra resource group $RG và environment $CAE"
az group show -n "$RG" -o none
LOCATION="$(az group show -n "$RG" --query location -o tsv)"
CAE_ID="$(az containerapp env show -g "$RG" -n "$CAE" --query id -o tsv)"
ACR="$(az acr list -g "$RG" --query '[0].name' -o tsv)"
[ -n "$ACR" ] || { echo "Không thấy Container Registry trong $RG" >&2; exit 1; }
ACR_ID="$(az acr show -n "$ACR" --query id -o tsv)"
ACR_SERVER="$(az acr show -n "$ACR" --query loginServer -o tsv)"
ACR_USER="$(az acr credential show -n "$ACR" --query username -o tsv)"
ACR_PASSWORD="$(az acr credential show -n "$ACR" --query 'passwords[0].value' -o tsv)"
SUBSCRIPTION_ID="$(az account show --query id -o tsv)"
TENANT_ID="$(az account show --query tenantId -o tsv)"
echo "location=$LOCATION  registry=$ACR_SERVER  subscription=$SUBSCRIPTION_ID"

# ---------- 2. Secret: sinh một lần, lưu vào state file ----------
log "Secret của Mahilo ($STATE_FILE)"
touch "$STATE_FILE"; chmod 600 "$STATE_FILE"
# shellcheck disable=SC1090
source "$STATE_FILE"
if [ -z "${MAHILO_ADMIN_TOKEN:-}" ]; then
  MAHILO_ADMIN_TOKEN="$(openssl rand -hex 24)"; echo "MAHILO_ADMIN_TOKEN=$MAHILO_ADMIN_TOKEN" >> "$STATE_FILE"
fi
if [ -z "${MAHILO_SECRET_KEY:-}" ]; then
  MAHILO_SECRET_KEY="$(openssl rand -hex 32)"; echo "MAHILO_SECRET_KEY=$MAHILO_SECRET_KEY" >> "$STATE_FILE"
fi

if [ -z "${GEMINI_API_KEY:-}" ]; then
  # Chạy lại script mà không nhập key: giữ key đã lưu trong Container App (nếu có).
  if az containerapp show -g "$RG" -n "$APP" -o none 2>/dev/null \
     && az containerapp secret list -g "$RG" -n "$APP" --query "[?name=='gemini-api-key'].name" -o tsv | grep -q gemini-api-key; then
    KEEP_GEMINI=true
  else
    KEEP_GEMINI=false
    if [ -t 0 ]; then
      read -rsp "GEMINI_API_KEY (Enter để bỏ qua, mọi agent sẽ chạy bằng Ollama): " GEMINI_API_KEY; echo
    fi
  fi
else
  KEEP_GEMINI=false
fi
USE_GEMINI=false
if [ -n "${GEMINI_API_KEY:-}" ] || [ "$KEEP_GEMINI" = true ]; then USE_GEMINI=true; fi

# ---------- 3. Biến môi trường theo profile Ollama + Gemini ----------
ENV_VARS=(
  "PORT=8000"
  "MAHILO_EXAMPLE=$MAHILO_EXAMPLE"
  "MAHILO_ADMIN_TOKEN=secretref:admin-token"
  "MAHILO_SECRET_KEY=secretref:secret-key"
  # LLM chung: Ollama nội bộ (port 80 của ingress internal, KHÔNG phải :11434)
  "MAHILO_LLM=ollama"
  "MAHILO_LLM_BASE_URL=$OLLAMA_URL"
  "MAHILO_LLM_MODEL=$OLLAMA_MODEL"
  # Agent nào chọn riêng "ollama:<model>" cũng gọi đúng Ollama nội bộ
  "MAHILO_OLLAMA_BASE_URL=$OLLAMA_URL"
  # Nhiều agent làm việc song song; giãn cách lời gọi để không vượt RPM của gói miễn phí
  "MAHILO_DELIVERY_WORKERS=8"
  "MAHILO_LLM_MIN_INTERVAL_MS=4000"
)
if [ "$USE_GEMINI" = true ]; then
  ENV_VARS+=(
    "GEMINI_API_KEY=secretref:gemini-api-key"
    "MAHILO_GEMINI_FALLBACK_MODELS=gemini-3.1-flash-lite-preview,gemini-flash-lite-latest"
    # Dev team: Author viết code, 3 reviewer
    "MAHILO_DEVTEAM_AUTHOR_LLM=gemini:gemini-3.5-flash"
    "MAHILO_DEVTEAM_BUGS_LLM=gemini:gemini-3-flash-preview"
    "MAHILO_DEVTEAM_DESIGN_LLM=gemini:gemini-3.1-flash-lite"
    "MAHILO_DEVTEAM_SECURITY_LLM=gemini:gemini-3.5-flash-lite"
    # Hội đồng nghiên cứu: 7 thành viên
    "MAHILO_RESEARCH_PI_LLM=gemini:gemini-3.5-flash"
    "MAHILO_RESEARCH_PHYSICIST_LLM=gemini:gemini-3-flash-preview"
    "MAHILO_RESEARCH_CHEMIST_LLM=gemini:gemini-3.1-flash-lite"
    "MAHILO_RESEARCH_ASTRONOMER_LLM=gemini:gemini-3.5-flash-lite"
    "MAHILO_RESEARCH_CS_LLM=gemini:gemini-flash-lite-latest"
    "MAHILO_RESEARCH_SKEPTIC_LLM=gemini:gemini-3-flash-preview"
    "MAHILO_RESEARCH_ENGINEER_LLM=gemini:gemini-3.6-flash"
    # Hội đồng thẩm định tính mới (chỉ dùng khi MAHILO_EXAMPLE=novelty): gán như lần chạy 2026-12-06
    "MAHILO_NOVELTY_CHAIR_LLM=gemini:gemini-flash-lite-latest"
    "MAHILO_NOVELTY_MAS_LLM=gemini:gemini-3.5-flash"
    "MAHILO_NOVELTY_HITL_LLM=gemini:gemini-3-flash-preview"
    "MAHILO_NOVELTY_CSCW_LLM=gemini:gemini-3.1-flash-lite-preview"
    "MAHILO_NOVELTY_ARCH_LLM=gemini:gemini-3.5-flash-lite"
    "MAHILO_NOVELTY_PROTO_LLM=gemini:gemini-3.5-flash-lite"
    "MAHILO_NOVELTY_SCOUT_LLM=gemini:gemini-3.5-flash"
    "MAHILO_NOVELTY_EVAL_LLM=gemini:gemini-3.1-flash-lite-preview"
    "MAHILO_NOVELTY_PRACT_LLM=gemini:gemini-3.1-flash-lite"
    "MAHILO_NOVELTY_ETHICS_LLM=gemini:gemini-3.1-flash-lite"
    "MAHILO_NOVELTY_R2_LLM=gemini:gemini-3-flash-preview"
    "MAHILO_NOVELTY_PRIOR_LLM=gemini:gemini-3-flash-preview"
    "MAHILO_NOVELTY_WRITER_LLM=gemini:gemini-3.5-flash"
  )
else
  warn "Không có GEMINI_API_KEY: mọi agent chạy bằng Ollama ($OLLAMA_MODEL). Chạy lại script với key để bật Gemini."
fi
if [ "$WITH_PYDANTICAI" = true ]; then
  ENV_VARS+=("MAHILO_PYDANTICAI_URL=http://$PY_APP" "MAHILO_PUBLIC_URL=http://$APP")
fi

SECRETS=("admin-token=$MAHILO_ADMIN_TOKEN" "secret-key=$MAHILO_SECRET_KEY")
if [ -n "${GEMINI_API_KEY:-}" ]; then SECRETS+=("gemini-api-key=$GEMINI_API_KEY"); fi

# ---------- 4. Container App mahilo-web ----------
if az containerapp show -g "$RG" -n "$APP" -o none 2>/dev/null; then
  log "$APP đã có: cập nhật secret và biến môi trường"
  az containerapp secret set -g "$RG" -n "$APP" --secrets "${SECRETS[@]}" -o none
  # Bỏ biến Gemini cũ nếu lần này chạy không có Gemini
  if [ "$USE_GEMINI" = false ]; then
    OLD="$(az containerapp show -g "$RG" -n "$APP" --query "properties.template.containers[0].env[?starts_with(name, 'MAHILO_DEVTEAM_') || starts_with(name, 'MAHILO_RESEARCH_') || starts_with(name, 'MAHILO_NOVELTY_') || name=='GEMINI_API_KEY'].name" -o tsv | tr '\n' ' ')"
    # shellcheck disable=SC2086
    [ -z "$OLD" ] || az containerapp update -g "$RG" -n "$APP" --remove-env-vars $OLD -o none
  fi
  az containerapp update -g "$RG" -n "$APP" --min-replicas 1 --max-replicas 1 --set-env-vars "${ENV_VARS[@]}" -o none
else
  log "Tạo $APP (image tạm, workflow GitHub Actions sẽ thay bằng image Mahilo)"
  az containerapp create -g "$RG" -n "$APP" --environment "$CAE" \
    --image mcr.microsoft.com/k8se/quickstart:latest \
    --ingress external --target-port 80 --transport auto \
    --cpu 0.5 --memory 1.0Gi --min-replicas 1 --max-replicas 1 \
    --registry-server "$ACR_SERVER" --registry-username "$ACR_USER" --registry-password "$ACR_PASSWORD" \
    --secrets "${SECRETS[@]}" \
    --env-vars "${ENV_VARS[@]}" -o none
fi
APP_ID="$(az containerapp show -g "$RG" -n "$APP" --query id -o tsv)"
APP_FQDN="$(az containerapp show -g "$RG" -n "$APP" --query properties.configuration.ingress.fqdn -o tsv)"

# ---------- 5. (Tuỳ chọn) PydanticAI engine ----------
PY_APP_ID=""
if [ "$WITH_PYDANTICAI" = true ]; then
  if ! az containerapp show -g "$RG" -n "$PY_APP" -o none 2>/dev/null; then
    log "Tạo $PY_APP (internal, cổng 8001)"
    az containerapp create -g "$RG" -n "$PY_APP" --environment "$CAE" \
      --image mcr.microsoft.com/k8se/quickstart:latest \
      --ingress internal --target-port 80 \
      --cpu 0.25 --memory 0.5Gi --min-replicas 1 --max-replicas 1 \
      --registry-server "$ACR_SERVER" --registry-username "$ACR_USER" --registry-password "$ACR_PASSWORD" \
      --env-vars "PYDANTICAI_MODEL=openai:$OLLAMA_MODEL" "OPENAI_BASE_URL=$OLLAMA_URL" "OPENAI_API_KEY=ollama" -o none
  fi
  PY_APP_ID="$(az containerapp show -g "$RG" -n "$PY_APP" --query id -o tsv)"
fi

# ---------- 6. Managed identity cho GitHub Actions (OIDC) ----------
log "Managed identity $IDENTITY"
if ! az identity show -g "$RG" -n "$IDENTITY" -o none 2>/dev/null; then
  az identity create -g "$RG" -n "$IDENTITY" -l "$LOCATION" -o none
fi
CLIENT_ID="$(az identity show -g "$RG" -n "$IDENTITY" --query clientId -o tsv)"
PRINCIPAL_ID="$(az identity show -g "$RG" -n "$IDENTITY" --query principalId -o tsv)"

OWNER="${GITHUB_REPO%%/*}"; REPO="${GITHUB_REPO##*/}"
REPO_JSON="$(curl -fsSL "https://api.github.com/repos/$GITHUB_REPO")"
REPO_NUM_ID="$(printf '%s' "$REPO_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')"
OWNER_NUM_ID="$(printf '%s' "$REPO_JSON" | python3 -c 'import json,sys; print(json.load(sys.stdin)["owner"]["id"])')"

add_fic() { # name subject
  if az identity federated-credential show -g "$RG" --identity-name "$IDENTITY" -n "$1" -o none 2>/dev/null; then
    echo "federated credential $1: đã có"
  else
    az identity federated-credential create -g "$RG" --identity-name "$IDENTITY" -n "$1" \
      --issuer https://token.actions.githubusercontent.com --audiences api://AzureADTokenExchange \
      --subject "$2" -o none
    echo "federated credential $1: $2"
  fi
}
add_fic gh-main        "repo:$OWNER/$REPO:ref:refs/heads/main"
add_fic gh-production  "repo:$OWNER/$REPO:environment:production"
add_fic gh-main-id       "repo:$OWNER@$OWNER_NUM_ID/$REPO@$REPO_NUM_ID:ref:refs/heads/main"
add_fic gh-production-id "repo:$OWNER@$OWNER_NUM_ID/$REPO@$REPO_NUM_ID:environment:production"

# ---------- 7. Quyền HẸP: pipeline này không đụng được app khác ----------
log "Phân quyền cho $IDENTITY"
assign() { # role scope
  for i in 1 2 3 4 5 6; do
    if az role assignment create --assignee-object-id "$PRINCIPAL_ID" --assignee-principal-type ServicePrincipal \
         --role "$1" --scope "$2" -o none 2>/dev/null; then
      echo "  $1 @ ${2##*/}"; return 0
    fi
    sleep 10  # identity mới tạo cần vài giây để Entra ID nhìn thấy
  done
  warn "Không gán được $1 trên $2"
}
RG_ID="$(az group show -n "$RG" --query id -o tsv)"
assign Reader      "$RG_ID"
assign AcrPush     "$ACR_ID"
assign Contributor "$ACR_ID"
assign Contributor "$CAE_ID"
assign Contributor "$APP_ID"
[ -z "$PY_APP_ID" ] || assign Contributor "$PY_APP_ID"

# ---------- 8. Kết quả ----------
log "Xong. Ghi các giá trị sau vào khối env: của .github/workflows/ci-cd.yml (đây là ID, không phải secret):"
cat <<OUT
AZURE_CLIENT_ID=$CLIENT_ID
AZURE_TENANT_ID=$TENANT_ID
AZURE_SUBSCRIPTION_ID=$SUBSCRIPTION_ID
AZURE_RESOURCE_GROUP=$RG
AZURE_ACR=$ACR

Web:          https://$APP_FQDN/ui/
Admin token:  $MAHILO_ADMIN_TOKEN   (giữ riêng; xem lại: grep MAHILO_ADMIN_TOKEN $STATE_FILE)
LLM:          Ollama $OLLAMA_MODEL qua $OLLAMA_URL$( [ "$USE_GEMINI" = true ] && echo " + Gemini cho dev team và các hội đồng" )
OUT
