package mahilo.bootstrap

import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import scala.concurrent.duration.*
import cats.effect.{IO, Resource}
import munit.CatsEffectSuite
import mahilo.adapters.http.{HttpServer, WebSocketHumanGateway}
import mahilo.adapters.local.*
import mahilo.application.{Mahilo, MahiloConfig, MahiloPorts}
import mahilo.application.service.AgentDefinition
import mahilo.bootstrap.templates.{CentralizedTemplates, TeamOfAgentsTemplates}

/** Giao diện web: file tĩnh được phục vụ, và /agents cho biết vai trò để tô màu tab. */
class WebUiSpec extends CatsEffectSuite:

  override def munitIOTimeout = 30.seconds

  private val server: Resource[IO, Int] =
    for
      store     <- Resource.eval(InMemoryMessageStore.make)
      sessions  <- Resource.eval(InMemorySessionRepository.make)
      telemetry <- Resource.eval(InMemoryTelemetry.make)
      gateway   <- Resource.eval(WebSocketHumanGateway.make)
      ports      = MahiloPorts(DemoBrain.llm, store, sessions, gateway, telemetry)
      agents     = (CentralizedTemplates.all ++ List(TeamOfAgentsTemplates.sales, TeamOfAgentsTemplates.product)).map(AgentDefinition(_))
      mahilo    <- Mahilo.resource(agents, List(TestKit.dispatcher), ports, MahiloConfig())
      port       = 20000 + scala.util.Random.nextInt(2000)
      _         <- HttpServer.resource(mahilo, gateway, "127.0.0.1", port, shutdownTimeout = Duration.Zero)
    yield port

  private val http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()
  private def get(port: Int, path: String) =
    IO.blocking(http.send(HttpRequest.newBuilder(URI.create(s"http://127.0.0.1:$port$path")).GET().build(), HttpResponse.BodyHandlers.ofString()))

  test("GET / chuyển sang /ui/, và /ui/ trả về trang HTML cùng file CSS/JS") {
    server.use { port =>
      for
        root  <- get(port, "/")
        index <- get(port, "/ui/")
        js    <- get(port, "/ui/app.js")
        css   <- get(port, "/ui/app.css")
        bad   <- get(port, "/ui/..%2Fmahilo-ui%2Findex.html")
        none  <- get(port, "/ui/khong-co.js")
      yield
        assertEquals(root.statusCode(), 302)
        assertEquals(root.headers().firstValue("Location").orElse(""), "/ui/")
        assertEquals(index.statusCode(), 200)
        assert(index.body().contains("MAHILO"), index.body().take(200))
        assert(index.headers().firstValue("Content-Type").orElse("").startsWith("text/html"))
        assertEquals(js.statusCode(), 200)
        assert(js.body().contains("new WebSocket"))
        assertEquals(css.statusCode(), 200)
        assertEquals(bad.statusCode(), 404)
        assertEquals(none.statusCode(), 404)
    }
  }

  test("/agents trả về vai trò: dispatcher và SalesAgent là orchestrator, còn lại là expert") {
    server.use { port =>
      get(port, "/agents").map { r =>
        val body = r.body()
        assert(body.contains("\"name\":\"dispatcher\""), body)
        def roleOf(name: String) =
          val i = body.indexOf(s"\"name\":\"$name\"")
          val j = body.indexOf("\"role\":", i)
          body.substring(j + 8, body.indexOf('"', j + 8))
        assertEquals(roleOf("dispatcher"), "orchestrator")
        assertEquals(roleOf("SalesAgent"), "orchestrator")
        assertEquals(roleOf("plumber"), "expert")
        assertEquals(roleOf("ProductAgent"), "expert")
      }
    }
  }
