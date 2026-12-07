package dev.botta.trantor.web.client

/** How a client treats one call, over what the client says for all of them. */
data class RequestOptions(
    /**
     * Which bodies the call logs if it is answered with 400 or more. `null` leaves it to its client, which logs both
     * unless its settings say otherwise: a call whose request carries credentials says `Response` or `None` here.
     */
    var loggedBodiesOnError: LoggedBodies? = null,
)
