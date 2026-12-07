package dev.botta.trantor.web.client

/**
 * Which bodies a call answered with a status of 400 or more writes to its error log. A client logs both unless it is
 * told otherwise: a call whose request carries credentials (a token exchange with its client secret, a signed SOAP
 * call) logs only the response, or none.
 */
enum class LoggedBodies {
    None,
    Request,
    Response,
    Both;

    internal val request get() = this == Request || this == Both
    internal val response get() = this == Response || this == Both
}
