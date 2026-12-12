package dev.botta.trantor.test.web

import dev.botta.json.values.JsonValue
import io.restassured.RestAssured
import io.restassured.config.ConnectionConfig.connectionConfig
import io.restassured.response.*
import io.restassured.specification.RequestSpecification

/**
 * A request to the application under test, built step by step and sent with [exec].
 *
 * It closes its connection once it has the response. One kept alive is still open when the test stops the server,
 * and a graceful stop waits about two seconds for it to go idle, in every test.
 */
class RequestBuilder(private val baseUrl: String = "") {
    private val requestSpecification = RestAssured.given().config(
        RestAssured.config().connectionConfig(connectionConfig().closeIdleConnectionsAfterEachResponse()),
    )
    private var whenAction: ((RequestSpecification) -> Response)? = null

    fun asAnonymous() = apply {}

    fun withHeader(name: String, value: String) = apply { requestSpecification.header(name, value) }

    fun body(json: JsonValue) = apply { requestSpecification.jsonBody(json) }

    fun post(endpoint: String, body: JsonValue? = null) = apply {
        whenAction = { it.post(baseUrl + endpoint) }
        if (body != null) body(body)
    }

    fun delete(endpoint: String, body: JsonValue? = null) = apply {
        whenAction = { it.delete(baseUrl + endpoint) }
        if (body != null) body(body)
    }

    fun put(endpoint: String, body: JsonValue? = null) = apply {
        whenAction = { it.put(baseUrl + endpoint) }
        if (body != null) body(body)
    }

    fun patch(endpoint: String, body: JsonValue? = null) = apply {
        whenAction = { it.patch(baseUrl + endpoint) }
        if (body != null) body(body)
    }

    fun get(endpoint: String) = apply {
        whenAction = { it.get(baseUrl + endpoint) }
    }

    fun exec(): ValidatableResponse {
        if (whenAction == null) throw Exception("Must define an action (post, get, put, ...)")
        return whenAction!!(requestSpecification.`when`()).then()
    }
}
