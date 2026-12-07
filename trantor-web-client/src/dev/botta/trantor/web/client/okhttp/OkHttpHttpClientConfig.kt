package dev.botta.trantor.web.client.okhttp

import dev.botta.trantor.web.client.HttpClientSettings
import dev.botta.trantor.web.client.LoggedBodies

/**
 * How an [OkHttpHttpClient] connects and logs. `addHttpClient()` builds it from [HttpClientSettings]; build it yourself
 * only for a client made by hand. Times are in milliseconds.
 */
data class OkHttpHttpClientConfig(
    /** Whether a redirect is followed, instead of returned as the response. */
    var followRedirects: Boolean = false,
    /** The longest a connection can go without a byte in either direction. */
    var idleTimeout: Int = 10_000,
    /** The longest a connection can take to open. 0 waits forever. */
    var connectTimeout: Int = 10_000,
    /** The longest a call can take, from sending the request to reading the whole response. 0 has no limit. */
    var requestTimeout: Int = 60_000,
    /** How long a connection nobody is using stays open, to be used again. */
    var keepAliveTimeout: Int = 300_000,
    /** The most idle connections the pool keeps open (OkHttp keeps them for every destination together). */
    var maxConnectionsPerDestination: Int = 1200,
    /** Which bodies a call answered with a status of 400 or more logs, unless its request says otherwise. */
    var loggedBodiesOnError: LoggedBodies = LoggedBodies.Both,
)
