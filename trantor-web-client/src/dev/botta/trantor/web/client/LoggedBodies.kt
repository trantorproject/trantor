package dev.botta.trantor.web.client

/**
 * Which bodies a call answered with a status of 400 or more writes to its error log. The request is where credentials
 * travel (a token exchange with its client secret, a signed SOAP call), and the response is what explains the error,
 * so a client logs only the response unless it is told otherwise.
 */
enum class LoggedBodies {
    None,
    Request,
    Response,
    Both;

    internal val request get() = this == Request || this == Both
    internal val response get() = this == Response || this == Both
}
