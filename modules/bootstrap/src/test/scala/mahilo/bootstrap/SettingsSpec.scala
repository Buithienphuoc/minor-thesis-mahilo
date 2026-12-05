package mahilo.bootstrap

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import cats.effect.IO
import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import org.http4s.*
import org.http4s.circe.*
import org.http4s.implicits.*
import mahilo.bootstrap.settings.*

/** Trang Settings: giao diện web > biến môi trường > .env, và API key không bao giờ lộ nguyên văn. */
class SettingsSpec extends CatsEffectSuite:

  private def tempStore(dotEnv: String, ui: String = "", environment: Map[String, String] = Map.empty): IO[SettingsStore] =
    IO.blocking {
      val dir = Files.createTempDirectory("mahilo-settings")
      Files.writeString(dir.resolve(".env"), dotEnv, StandardCharsets.UTF_8)
      if ui.nonEmpty then Files.writeString(dir.resolve(".env.local"), ui, StandardCharsets.UTF_8)
      dir
    }.flatMap(dir => SettingsStore.load(dir.resolve(".env.local").toString, dir.resolve(".env").toString, environment))

  test("thứ tự ưu tiên: Settings > biến môi trường > .env > mặc định") {
    for
      store <- tempStore(
                 "MAHILO_LLM=openai\nMAHILO_LLM_MODEL=gpt-4o-mini\nMAHILO_EXAMPLE=team\n",
                 environment = Map("MAHILO_LLM_MODEL" -> "from-env")
               )
      _     <- store.update(Map("MAHILO_LLM" -> Some("ollama")))
      env   <- store.snapshot
      ui    <- store.current
    yield
      assertEquals(env("MAHILO_LLM"), Some("ollama"))
      assertEquals(env("MAHILO_LLM_MODEL"), Some("from-env"))
      assertEquals(env("MAHILO_EXAMPLE"), Some("team"))
      assertEquals(env("MAHILO_ENGINE"), None)
      assertEquals(store.resolve(ui, "MAHILO_LLM").source, SettingSource.Ui)
      assertEquals(store.resolve(ui, "MAHILO_LLM_MODEL").source, SettingSource.Environment)
      assertEquals(store.resolve(ui, "MAHILO_EXAMPLE").source, SettingSource.DotEnvFile)
      assertEquals(store.resolve(ui, "MAHILO_ENGINE").source, SettingSource.Default)
  }

  test("giá trị rỗng trên Settings tắt được giá trị trong .env; None thì quay về .env") {
    for
      store <- tempStore("MAHILO_POLICIES=anti_loop\n")
      _     <- store.update(Map("MAHILO_POLICIES" -> Some("")))
      off   <- store.snapshot
      _     <- store.update(Map("MAHILO_POLICIES" -> None))
      back  <- store.snapshot
    yield
      assertEquals(off("MAHILO_POLICIES"), None)
      assertEquals(back("MAHILO_POLICIES"), Some("anti_loop"))
  }

  test("lựa chọn được ghi xuống file và đọc lại được sau khi khởi động lại") {
    for
      store  <- tempStore("", "MAHILO_LLM=\"gemini\"\n")
      _      <- store.update(Map("GEMINI_API_KEY" -> Some("AIzaSyTHIS-IS-A-TEST-KEY")))
      text   <- IO.blocking(Files.readString(store.file))
      reload <- SettingsStore.load(store.file.toString, "khong-co-file.env", Map.empty)
      env    <- reload.snapshot
    yield
      assert(text.contains("GEMINI_API_KEY=\"AIzaSyTHIS-IS-A-TEST-KEY\""), text)
      assertEquals(env("MAHILO_LLM"), Some("gemini"))
      assertEquals(env("GEMINI_API_KEY"), Some("AIzaSyTHIS-IS-A-TEST-KEY"))
  }

  test("API: GET che API key, PUT từ chối biến không có trong danh mục, PUT null bỏ ghi đè") {
    val running = RunningSetup("all", "fake", "", None, 0L)
    for
      store <- tempStore("ANTHROPIC_API_KEY=sk-ant-api03-SECRET-VALUE-1234\nMAHILO_LLM=anthropic\n")
      app    = SettingsRoutes(store, running, IO.unit).routes.orNotFound
      got   <- app.run(Request[IO](Method.GET, uri"/api/settings")).flatMap(_.as[String])
      bad   <- app.run(Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("PORT" -> "9000".asJson)))
      ok    <- app.run(Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("MAHILO_LLM" -> "fake".asJson)))
      env1  <- store.snapshot
      _     <- app.run(Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("MAHILO_LLM" -> Json.Null)))
      env2  <- store.snapshot
    yield
      assert(!got.contains("SECRET-VALUE"), got)
      assert(got.contains(SecretMask("sk-ant-api03-SECRET-VALUE-1234")), got)
      assertEquals(bad.status, Status.BadRequest)
      assertEquals(ok.status, Status.Ok)
      assertEquals(env1("MAHILO_LLM"), Some("fake"))
      assertEquals(env2("MAHILO_LLM"), Some("anthropic"))
  }

  test("SecretMask chỉ để lộ 4 ký tự đầu và cuối") {
    assertEquals(SecretMask("sk-ant-api03-abcdefgh"), "sk-a…efgh")
    assertEquals(SecretMask("short"), "••••••")
    assertEquals(SecretMask(""), "")
  }
