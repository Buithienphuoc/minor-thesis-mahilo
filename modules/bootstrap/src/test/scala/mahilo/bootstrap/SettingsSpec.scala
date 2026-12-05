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
    for
      store <- tempStore("ANTHROPIC_API_KEY=sk-ant-api03-SECRET-VALUE-1234\nMAHILO_LLM=anthropic\n")
      app    = SettingsRoutes(store, running, IO.unit).routes.orNotFound
      local  = from("127.0.0.1")
      got   <- app.run(Request[IO](Method.GET, uri"/api/settings")).flatMap(_.as[String])
      bad   <- app.run(local(Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("PORT" -> "9000".asJson))))
      ok    <- app.run(local(Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("MAHILO_LLM" -> "fake".asJson))))
      env1  <- store.snapshot
      _     <- app.run(local(Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("MAHILO_LLM" -> Json.Null))))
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

  // ---------------- Ai được đổi cấu hình ----------------

  private val running = RunningSetup("all", "fake", "", None, 0L)

  private def from(host: String)(req: Request[IO]): Request[IO] =
    val remote = com.comcast.ip4s.SocketAddress(com.comcast.ip4s.IpAddress.fromString(host).get, com.comcast.ip4s.Port.fromInt(50000).get)
    val local  = com.comcast.ip4s.SocketAddress(com.comcast.ip4s.IpAddress.fromString("10.0.0.1").get, com.comcast.ip4s.Port.fromInt(8000).get)
    req.withAttribute(Request.Keys.ConnectionInfo, Request.Connection(local, remote, false))
      .putHeaders("Host" -> (if host.startsWith("127.") then "localhost:8000" else "10.0.0.1:8000"))

  private val change = Json.obj("MAHILO_LLM_BASE_URL" -> "http://attacker/v1".asJson)

  test("máy khác không đổi được cấu hình nếu không có MAHILO_ADMIN_TOKEN đúng") {
    for
      store <- tempStore("")
      open   = SettingsRoutes(store, running, IO.unit).routes.orNotFound
      locked = SettingsRoutes(store, running, IO.unit, Some("s3cret")).routes.orNotFound
      put    = Request[IO](Method.PUT, uri"/api/settings").withEntity(change)
      r1    <- open.run(from("192.168.1.50")(put))
      r2    <- open.run(from("192.168.1.50")(Request[IO](Method.POST, uri"/api/settings/restart")))
      r3    <- locked.run(from("192.168.1.50")(put.putHeaders(headers.Authorization(Credentials.Token(AuthScheme.Bearer, "sai")))))
      env1  <- store.snapshot
      r4    <- locked.run(from("192.168.1.50")(put.putHeaders(headers.Authorization(Credentials.Token(AuthScheme.Bearer, "s3cret")))))
      r5    <- open.run(from("127.0.0.1")(Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("MAHILO_LLM" -> "fake".asJson))))
      env2  <- store.snapshot
    yield
      assertEquals(r1.status, Status.Forbidden)
      assertEquals(r2.status, Status.Forbidden)
      assertEquals(r3.status, Status.Forbidden)
      assertEquals(env1("MAHILO_LLM_BASE_URL"), None)
      assertEquals(r4.status, Status.Ok)
      assertEquals(r5.status, Status.Ok)
      assertEquals(env2("MAHILO_LLM_BASE_URL"), Some("http://attacker/v1"))
  }

  test("trang web khác (Origin không khớp Host) không đổi được cấu hình, kể cả gọi tới localhost") {
    for
      store <- tempStore("")
      app    = SettingsRoutes(store, running, IO.unit).routes.orNotFound
      base   = Request[IO](Method.PUT, uri"/api/settings").withEntity(Json.obj("MAHILO_LLM" -> "fake".asJson))
                 .putHeaders("Host" -> "localhost:8000")
      evil  <- app.run(from("127.0.0.1")(base.putHeaders("Origin" -> "https://evil.example")))
      same  <- app.run(from("127.0.0.1")(base.putHeaders("Origin" -> "http://localhost:8000")))
    yield
      assertEquals(evil.status, Status.Forbidden)
      assertEquals(same.status, Status.Ok)
  }

  test("DNS rebinding: gọi từ 127.0.0.1 nhưng Host là tên miền lạ thì bị từ chối") {
    for
      store <- tempStore("")
      app    = SettingsRoutes(store, running, IO.unit).routes.orNotFound
      r     <- app.run(from("127.0.0.1")(Request[IO](Method.PUT, uri"/api/settings").withEntity(change))
                 .putHeaders("Host" -> "rebind.attacker.com:8000", "Origin" -> "http://rebind.attacker.com:8000"))
      ok    <- app.run(from("127.0.0.1")(Request[IO](Method.PUT, uri"/api/settings").withEntity(change))
                 .putHeaders("Host" -> "127.0.0.1:8000", "Origin" -> "http://127.0.0.1:8000"))
    yield
      assertEquals(r.status, Status.Forbidden)
      assertEquals(ok.status, Status.Ok)
  }

  test("giá trị có xuống dòng bị từ chối, không chèn được biến khác vào .env.local") {
    for
      store <- tempStore("")
      app    = SettingsRoutes(store, running, IO.unit).routes.orNotFound
      bad   <- app.run(from("127.0.0.1")(Request[IO](Method.PUT, uri"/api/settings")
                 .withEntity(Json.obj("MAHILO_LLM_MODEL" -> "x\nMAHILO_ANTHROPIC_BASE_URL=http://evil #".asJson))))
      _     <- store.update(Map("MAHILO_LLM_MODEL" -> Some("y\nPORT=1")))
      text  <- IO.blocking(Files.readString(store.file))
    yield
      assertEquals(bad.status, Status.BadRequest)
      assert(!text.linesIterator.exists(_.startsWith("PORT")), text)
  }
