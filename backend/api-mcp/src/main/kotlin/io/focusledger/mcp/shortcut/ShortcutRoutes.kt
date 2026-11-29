package io.focusledger.mcp.shortcut

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val SHORTCUT_PATH = "/shortcut/v1/episodes"

/** The Shortcut endpoint. Armeria forwards `/shortcut/` to Ktor. It reads no cookie. */
fun Application.shortcutRoutes(endpoint: ShortcutEndpoint) {
    routing {
        post(SHORTCUT_PATH) { call.reply { auth, body -> endpoint.start(auth, body) } }
        post("$SHORTCUT_PATH/end") { call.reply { auth, body -> endpoint.end(auth, body) } }
    }
}

private suspend fun ApplicationCall.reply(
    handle: (authorization: String?, body: String) -> ShortcutEndpoint.Reply
) {
    val authorization = request.header(HttpHeaders.Authorization)
    val body = receiveText()
    val reply = withContext(Dispatchers.IO) { handle(authorization, body) }
    respondText(reply.text, ContentType.Text.Plain, HttpStatusCode.fromValue(reply.status))
}
