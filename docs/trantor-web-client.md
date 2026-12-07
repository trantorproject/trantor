# trantor-web-client

The HTTP client of Trantor: `HttpClient`, an abstraction with one implementation on **OkHttp**, streaming and
Server-Sent Events included.

---

## The client of the application

```kotlin
services.addHttpClient()
```

`addHttpClient()` registers one `HttpClient` for the whole application, so everybody shares its connections.
It reads `HttpClientSettings` from the `httpClient` section:

```json
{ "httpClient": { "connectTimeout": 5000, "requestTimeout": 30000 } }
```

| Setting | Default | What it is |
|---|---|---|
| `connectTimeout` | `10000` | The longest a connection can take to open, in milliseconds. 0 waits forever |
| `idleTimeout` | `10000` | The longest a connection can go without a byte in either direction |
| `requestTimeout` | `60000` | The longest a call can take, from sending to reading the whole response. 0 has no limit |
| `keepAliveTimeout` | `300000` | How long a connection nobody uses stays open, to be used again |
| `maxConnectionsPerDestination` | `1200` | |
| `followRedirects` | `false` | |
| `loggedBodiesOnError` | `Both` | Which bodies a call answered with 400 or more logs: `None`, `Request`, `Response` or `Both` (see [Logs](#logs)) |

In code, `addHttpClient { settings, _ -> settings.requestTimeout = 0 }`. An `HttpClient` registered before is
kept.

When there is an `OpenTelemetry` in the container, every call is traced (see
[trantor-opentelemetry](trantor-opentelemetry.md)). Without one, the client is OkHttp as it is.

### A client with a name

A key gives another client, with its own section and its own connections, for the calls that need a different
one — another proxy, other certificates:

```kotlin
services.addHttpClient("payments") { settings, _ -> settings.connectTimeout = 2000 }
```

```kotlin
class PaymentGateway(@ServiceKey("payments") private val http: HttpClient)
```

It reads `httpClient.payments`, and does not inherit what `httpClient` says.

A long wait is usually a property of one call, not of a client: a stream takes its own timeouts (below), so a
slow endpoint rarely needs a client of its own.

---

## Calls

```kotlin
val response = http.get("https://api.example.com/orders/7", mapOf("Accept" to "application/json"))
val created = http.post("https://api.example.com/orders", """{"sku":"A-1"}""")
```

`HttpResponse` has `status`, `body`, `bodyBytes`, `contentType` and `headers`. A status of 4xx or 5xx is a
response, not an exception; a call that gets no answer, or that cannot be sent (a URL without `http://` or
`https://`, a body of a type the client does not know), throws `HttpClientError`, with the cause inside.

A body is a `String`, sent as `application/json` unless the request says another `Content-Type`, or a
`MultipartBody` for forms with files.

Every call carries the correlation id of the logs (`cid` in the MDC) as `X-Request-Id`, which is where a
Trantor server reads it, so the next service logs under the same one. A request that sets its own
`X-Request-Id` keeps it.

---

## Logs

Every call writes a line with its method, its URL, its status and how long it took, at `INFO`:

```
POST https://api.example.com/orders Response: 201 (84.2ms)
```

The URL is redacted as in a trace: credentials in it become `REDACTED:REDACTED`, and the values of the query keys
that carry signatures (`sig`, `X-Amz-Signature` and the others OpenTelemetry lists) become `REDACTED`.

A call answered with 400 or more writes it at `ERROR`, with the bodies `loggedBodiesOnError` says: by default both,
the request and the response. Each body is cut to its first 4096 characters, and a body that is not text is only
named (`MultipartBody`). A stream (`http.stream(...)`) logs `(stream)` instead of the time, and never its response
body, which its caller reads.

```
POST https://api.example.com/orders Response: 422 (51.0ms)
Request Body: {"sku":"A-1"}
Response Body: {"error":"sku A-1 does not exist"}
```

A call whose request carries credentials (a token exchange with its client secret, a signed SOAP call) logs only the
response (`Response`), or nothing (`None`). A client says it for all its calls, in its section
(`"httpClient": { "loggedBodiesOnError": "Response" }`), and a request says it for itself in its options, over what
its client says:

```kotlin
val options = RequestOptions(loggedBodiesOnError = LoggedBodies.None)
http.post(HttpRequest(tokenUrl, "client_secret=$secret", options = options))
```

`HttpRequest.toString()` shows the URL redacted, the type and length of the body and the names of the headers, not
their values, so a request that ends in a log line or the message of an exception does not carry its credentials
there either.

---

## Streams

`stream` gives the response as soon as its headers arrive, and the body as it is received. It has to be closed.

```kotlin
http.stream(HttpMethods.Post, HttpRequest(url, body), StreamOptions(readTimeout = 120_000)).use { response ->
    SseReader(response.lines()).events().forEach { event -> println(event.data) }
}
```

A stream is not bounded by `requestTimeout`: it ends when the server goes silent for longer than
`StreamOptions.readTimeout` (the `idleTimeout` of the client if not given), or when `totalTimeout` runs out.
`cancel()` stops it from another thread.

`stream` blocks until the headers arrive, which for a server that answers all at once is the whole call, and
there is no response yet to call `cancel()` on. A `Cancellation` (from `trantor-primitives`) in the options
stops the call at any point:

```kotlin
val cancellation = Cancellation()

http.stream(HttpMethods.Post, HttpRequest(url, body), StreamOptions(cancellation = cancellation)).use { ... }

// from another thread
cancellation.cancel()
```

A call cut while it waits fails with `HttpClientError`; one cut while its body is read ends where it was cut,
as `cancel()` ends it, so the caller checks its cancellation before taking what it read as the whole body. The
client listens from before it opens the call until the response is closed, so one token can be reused for
many calls.
