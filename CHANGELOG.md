# Changelog

All notable changes to Trantor. Versions before 0.9.0 are in the git history.

## [0.13.0] - 2026-12-21

### Breaking

- **trantor-bom:** `dev.botta:json` is 2.0.0, where it was 1.0.0. The `OrThrow` getters of `JsonObject`
  (`getStringOrThrow`, `getIntOrThrow`, `getObjectOrThrow` and the others) throw `JsonFieldError`, which extends
  `Exception` and has the `key`, where they threw `IllegalAccessError`. Code that caught `IllegalAccessError` from
  them catches `JsonFieldError`.

## [0.12.0] - 2026-12-20

### Breaking

- **trantor-config:** `config.required(path)` takes a blank value, empty or only whitespace, as missing, and throws
  `RequiredConfigError` with the message `Missing required config <path>: it is blank` and `isBlank` set. An
  environment variable left empty in a deployment passed as a value. The same applies to a `@ConfigValue` parameter
  without a default, which reads with `required`: an empty value for a `Boolean` fails, where it was `false`. To
  accept an empty value, read it with `config[path]`, or give the parameter a default.

## [0.11.2] - 2026-12-13

### Fixed

- **trantor-test:** `RequestBuilder` reads the whole body of a response sent in chunks, such as a CSV written while
  its rows are read. Since 0.11.1 it closed its connection as soon as the headers arrived, and reading that body
  failed with `Socket closed`. It keeps its connection alive again: a test stops its server without waiting, with
  `app.stop(0)` (docs/testing.md).

## [0.11.1] - 2026-12-12

### Fixed

- **trantor-test:** `RequestBuilder` closes its connection once it has the response. It kept it alive, so a test that
  stopped its server after a request waited about two seconds for the graceful stop to drop that connection, in
  every test.

## [0.11.0] - 2026-12-07

### Breaking

- **trantor-web-client:** a request that cannot be sent (a URL without `http://` or `https://`, a body of a type the
  client does not know) throws `HttpClientError`, where it threw `IllegalArgumentException` or
  `UnsupportedOperationException` and logged nothing. Code that caught those catches `HttpClientError`, whose
  `cause` is the original exception.

### Added

- **trantor-web-client:** which bodies a call answered with 400 or more logs can be chosen, for a call whose request
  carries credentials (a token exchange with its client secret, a signed call): `httpClient.loggedBodiesOnError`
  (`None`, `Request`, `Response` or `Both`, the default, as before) for a client, and
  `HttpRequest(options = RequestOptions(loggedBodiesOnError = ...))` for one call, over what its client says.

### Changed

- **trantor-web-client:** each body a failed call logs is cut to its first 4096 characters, and the response body is
  read in the charset its content type says, where it was always read as UTF-8.
- **trantor-web-client:** a stream answered with 400 or more logs its line at `ERROR`, with the request body
  `loggedBodiesOnError` says, where it logged it at `INFO`. It never logs its response body, which its caller reads.
- **trantor-web-client:** the URL in the log lines of `OkHttpHttpClient` is redacted as in the spans of the client:
  credentials in it, and the values of the query keys that carry signatures, become `REDACTED`.
- **trantor-web-client:** `HttpRequest.toString()` shows the type and length of the body and the names of the
  headers, where it showed the body and the values of the headers, and its URL redacted.
- **trantor-data:** every after-commit and after-rollback action of a `JdbcTransaction` runs even when one before it
  throws. The first failure is thrown once they all ran, with the others as suppressed. An `Error` of the JVM stops
  them.

### Fixed

- **trantor-data:** what waits for the commit of a `JdbcTransaction` runs once the transaction is closed. It ran while
  the transaction was still the current one, so a job dispatched there, a queued event handler or a cache write threw
  `ConcurrentModificationException` out of a commit that had already happened, and the actions after it were lost.
- **trantor-data:** a `JdbcTransaction` whose connection cannot go back to auto commit still closes and gives its
  connection back. Its thread kept it as the transaction in course, and the next request there nested in it.
- **trantor-core:** `transactional {}` throws what its block threw when the rollback fails too, with the failure of
  the rollback as suppressed, where that failure replaced it.

## [0.10.1] - 2026-11-05

### Fixed

- **trantor-hosting:** a `DefaultHost` that is discarded can be collected. Its JVM shutdown hook held the host, and
  with it every service, until the JVM exited, so a process that builds several hosts (tests, for example) kept all
  of them in memory. The hook now holds only the host's lifetime.

## [0.10.0] - 2026-10-16

### Breaking

- **trantor-core:** Trantor uses cqbus 3.0.0, where an `Identity` has `grants` where it had `roles`: a grant is any
  string the application encodes in it, a role, a permission or a permission with a scope. `override val roles` is
  now `override val grants`, `identity.roles` is now `identity.grants`, `@RolesAuthorization(roles = [...])` is now
  `@GrantsAuthorization(grants = [...])` and `RolesAuthorizationMiddleware` is now `GrantsAuthorizationMiddleware`.
  `SystemIdentity` has the grant `system`.
- **trantor-core:** a queued event handler that throws makes its job fail, so the queue gives it again, where the
  failure was logged and the job ended well: a queued handler has to be idempotent. A job that cannot be run stays on
  its queue too, where it was dropped: one with a handler or an event this application does not know
  (`EventHandlerNotRegisteredError`, `EventClassNotFound`), a job type it does not know or a body that does not
  parse. So a job of the release being deployed is not lost on an instance of the previous one. How many times a job
  is retried, and where it ends, is up to the queue: on SQS, its redrive policy and dead letter queue.

### Changed

- **trantor-core:** the `memory` queue discards a message given `maxReceiveCount` times, `5` by default, with an
  error in the log, since it has no dead letter queue and nothing else would stop a job that always fails. `null`
  gives it for ever.

## [0.9.0] - 2026-10-02

### Breaking

- **trantor-web:** the HTTP server listens on port `8080` by default, where it listened on `80`. Set
  `httpServer.port` to keep `80`.
- **trantor-core:** `QueueFactory.createFromConfig(name, config: Config)` is now
  `createFromConfig(name, section: ConfigSection)`: a queue driver gets the section the queue is declared in
  (`jobs.queues.<key>`) and reads its settings from there.
- **trantor-queues-sqs:** an SQS queue reads its settings from its own declaration, `jobs.queues.<key>`, where it
  read them from `queues.<name>`. Move `region`, `endpointOverride`, `pollMaxMessages`, `pollWaitTimeSeconds` and
  `pollVisibilityTimeout` into the section of the queue; `aws.region` and `aws.endpointOverride` still apply to a
  queue that names none.

### Added

- **trantor-core, trantor-web:** `app.addHandler<PlaceOrderHandler>()` registers a handler by its class, for the
  request its declaration names. The container builds one for every request, with the scoped services of that
  request. A class that is not a handler, or whose request is a type parameter, fails when it is registered.
  `app.addHandler(handler)` registers an instance, context aware or not.
- **trantor-hosting, trantor-config:** the arguments of `builder(args)` are read as configuration, as .NET reads
  them: `--key=value`, `key=value`, `--key value` and `--flag`. They override the settings files and the
  environment variables, and `--env staging` picks the settings file. `ConfigManager.addCommandLine(args)` adds
  them to any configuration.
- **trantor-core:** a `memory` queue driver, which `JobsModule` registers, for development, tests and applications
  that run as a single instance. A poll waits for a message, a polled message is hidden for
  `pollVisibilityTimeout` and comes back as a retry, and `delaySeconds` holds a message back. Its settings have the
  names of those of `sqs`, so a queue can change driver and keep them.
