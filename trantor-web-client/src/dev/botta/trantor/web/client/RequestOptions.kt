package dev.botta.trantor.web.client

/** How a client treats one call, over what the client says for all of them. */
data class RequestOptions(
    /**
     * Which bodies the call logs if it is answered with 400 or more. `null` leaves it to the client: `None` for a call
     * that carries credentials, `Response` for one that carries them only in its request.
     */
    var loggedBodiesOnError: LoggedBodies? = null,
)
