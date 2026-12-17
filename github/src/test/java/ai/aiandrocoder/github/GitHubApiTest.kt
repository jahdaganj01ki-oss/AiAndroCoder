package ai.aiandrocoder.github

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubApiTest {

    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

    private fun apiWith(engine: MockEngine, token: String? = "test-token"): GitHubApi =
        GitHubApi(
            HttpClient(engine) {
                install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
            },
            tokenProvider = { token },
            apiBaseUrl = "https://api.github.test",
            deviceCodeUrl = "https://github.test/device/code",
            tokenUrl = "https://github.test/token"
        )

    @Test
    fun `get user maps login`() = runTest {
        val engine = MockEngine {
            respond("""{"login":"david","name":"David"}""", HttpStatusCode.OK, jsonHeaders)
        }
        val result = apiWith(engine).getUser()
        assertTrue(result is GitHubResult.Success)
        assertEquals("david", (result as GitHubResult.Success).value.login)
    }

    @Test
    fun `unauthorized maps to reconnect hint`() = runTest {
        val engine = MockEngine {
            respond("""{"message":"Bad credentials"}""", HttpStatusCode.Unauthorized, jsonHeaders)
        }
        val result = apiWith(engine).getUser()
        assertTrue(result is GitHubResult.Failure)
        assertTrue((result as GitHubResult.Failure).unauthorized)
        assertTrue(result.message.contains("neu verbinden"))
    }

    @Test
    fun `missing token fails without request`() = runTest {
        val engine = MockEngine { respond("{}", HttpStatusCode.OK, jsonHeaders) }
        val result = apiWith(engine, token = null).listRepos()
        assertTrue(result is GitHubResult.Failure)
        assertTrue((result as GitHubResult.Failure).message.contains("Nicht mit GitHub verbunden"))
    }

    @Test
    fun `list repos maps fields`() = runTest {
        val engine = MockEngine {
            respond(
                """[{"full_name":"david/app","name":"app","owner":{"login":"david"},"private":true,"default_branch":"main","description":"Test"}]""",
                HttpStatusCode.OK, jsonHeaders
            )
        }
        val result = apiWith(engine).listRepos()
        val repos = (result as GitHubResult.Success).value
        assertEquals(1, repos.size)
        assertEquals("david/app", repos[0].fullName)
        assertTrue(repos[0].isPrivate)
    }

    @Test
    fun `push creates blobs tree commit and work branch`() = runTest {
        val paths = mutableListOf<String>()
        val engine = MockEngine { request ->
            paths += request.url.encodedPath
            when {
                request.url.encodedPath.endsWith("/git/blobs") ->
                    respond("""{"sha":"blob1"}""", HttpStatusCode.Created, jsonHeaders)
                request.url.encodedPath.endsWith("/git/trees") ->
                    respond("""{"sha":"tree1"}""", HttpStatusCode.Created, jsonHeaders)
                request.url.encodedPath.endsWith("/git/commits") ->
                    respond("""{"sha":"commit1"}""", HttpStatusCode.Created, jsonHeaders)
                request.url.encodedPath.endsWith("/git/refs") ->
                    respond("""{"ref":"refs/heads/agent/x","object":{"sha":"commit1"}}""", HttpStatusCode.Created, jsonHeaders)
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val result = apiWith(engine).pushToWorkBranch(
            "david", "app", "base1", "todo-1", "Agent-Lauf",
            listOf(RepoFile("Main.kt", "code".toByteArray()))
        )
        val push = (result as GitHubResult.Success).value
        assertEquals("agent/todo-1", push.branch)
        assertEquals("commit1", push.commitSha)
        assertEquals(4, paths.size)
    }

    @Test
    fun `direct push updates the branch ref`() = runTest {
        val methods = mutableListOf<String>()
        val engine = MockEngine { request ->
            methods += request.method.value + " " + request.url.encodedPath
            when {
                request.url.encodedPath.endsWith("/git/blobs") ->
                    respond("""{"sha":"blob1"}""", HttpStatusCode.Created, jsonHeaders)
                request.url.encodedPath.endsWith("/git/trees") ->
                    respond("""{"sha":"tree1"}""", HttpStatusCode.Created, jsonHeaders)
                request.url.encodedPath.endsWith("/git/commits") ->
                    respond("""{"sha":"commit1"}""", HttpStatusCode.Created, jsonHeaders)
                request.url.encodedPath.endsWith("/git/refs/heads/main") ->
                    respond("""{"ref":"refs/heads/main","object":{"sha":"commit1"}}""", HttpStatusCode.OK, jsonHeaders)
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val result = apiWith(engine).pushToBranch(
            "david", "app", "main", "base1", "Agent-Lauf",
            listOf(RepoFile("Main.kt", "code".toByteArray()))
        )
        val push = (result as GitHubResult.Success).value
        assertEquals("main", push.branch)
        assertEquals("commit1", push.commitSha)
        assertTrue(methods.any { it.startsWith("PATCH") && it.endsWith("/git/refs/heads/main") })
    }

    @Test
    fun `sync stops on foreign remote sha`() = runTest {
        val engine = MockEngine {
            respond(
                """{"ref":"refs/heads/main","object":{"sha":"remote-new","type":"commit"}}""",
                HttpStatusCode.OK, jsonHeaders
            )
        }
        val sync = RepoSync(apiWith(engine))
        val result = sync.pushProject(
            "david", "app", "main", baseSha = "old-base",
            branchSuffix = "x", message = "m",
            files = listOf(RepoFile("a.txt", "a".toByteArray()))
        )
        assertTrue(result is GitHubResult.Failure)
        assertTrue((result as GitHubResult.Failure).message.contains("Konflikt"))
    }

    @Test
    fun `device flow polls pending then token`() = runTest {
        var calls = 0
        val engine = MockEngine {
            calls++
            if (calls == 1) {
                respond("""{"error":"authorization_pending"}""", HttpStatusCode.OK, jsonHeaders)
            } else {
                respond("""{"access_token":"gho_abc","token_type":"bearer"}""", HttpStatusCode.OK, jsonHeaders)
            }
        }
        val api = apiWith(engine)
        assertTrue(api.pollDeviceToken("cid", "dc") is DevicePollResult.Pending)
        val token = api.pollDeviceToken("cid", "dc")
        assertEquals("gho_abc", (token as DevicePollResult.Token).accessToken)
    }
}
