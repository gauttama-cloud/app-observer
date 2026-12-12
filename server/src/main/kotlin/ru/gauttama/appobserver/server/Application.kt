package ru.gauttama.appobserver.server

import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.callloging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import io.ktor.util.AttributeKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.slf4j.event.Level
import ru.gauttama.appobserver.server.ai.AiAnalysisToggle
import ru.gauttama.appobserver.server.ai.AnalysisCache
import ru.gauttama.appobserver.server.ai.AnalysisService
import ru.gauttama.appobserver.server.ai.AnalysisWorker
import ru.gauttama.appobserver.server.ai.LlmProvider
import ru.gauttama.appobserver.server.ai.LlmProviderFactory
import ru.gauttama.appobserver.server.ai.MockLlmProvider
import ru.gauttama.appobserver.server.ai.SafeLlmGateway
import ru.gauttama.appobserver.server.ai.TokenBudget
import ru.gauttama.appobserver.server.db.DatabaseFactory
import ru.gauttama.appobserver.server.distribution.DistributionService
import ru.gauttama.appobserver.server.distribution.DistributionServiceKey
import ru.gauttama.appobserver.server.distribution.distributionAdminRoutes
import ru.gauttama.appobserver.server.distribution.distributionPublicRoutes
import ru.gauttama.appobserver.server.distribution.mail.MailSender
import ru.gauttama.appobserver.server.distribution.mail.NoopMailSender
import ru.gauttama.appobserver.server.distribution.mail.RecordingMailSender
import ru.gauttama.appobserver.server.distribution.mail.SmtpMailSender
import ru.gauttama.appobserver.server.distribution.messenger.DisabledMessengerSender
import ru.gauttama.appobserver.server.distribution.messenger.MessengerSender
import ru.gauttama.appobserver.server.distribution.messenger.TelegramMessengerSender
import ru.gauttama.appobserver.server.distribution.storage.ApkStorage
import ru.gauttama.appobserver.server.distribution.storage.FileApkStorage
import ru.gauttama.appobserver.server.ingress.EventQueue
import ru.gauttama.appobserver.server.ingress.PostgresEventQueue
import ru.gauttama.appobserver.server.plugins.configureBodySizeLimit
import ru.gauttama.appobserver.server.routes.ForbiddenException
import ru.gauttama.appobserver.server.routes.TooManyRequestsException
import ru.gauttama.appobserver.server.routes.adminRoutes
import ru.gauttama.appobserver.server.routes.analysisRoutes
import ru.gauttama.appobserver.server.routes.configRoutes
import ru.gauttama.appobserver.server.routes.healthRoutes
import ru.gauttama.appobserver.server.routes.sessionRoutes
import ru.gauttama.appobserver.server.routes.testRunRoutes
import ru.gauttama.appobserver.server.routes.toggleRoutes
import ru.gauttama.appobserver.server.security.AdminPasswordAuth
import ru.gauttama.appobserver.server.security.AdminSessionStore
import ru.gauttama.appobserver.server.security.DeviceAuth
import ru.gauttama.appobserver.server.security.LoginRateLimiter
import ru.gauttama.appobserver.server.security.RateLimiter
import ru.gauttama.appobserver.server.security.ServiceUnavailableException
import ru.gauttama.appobserver.server.security.UnauthorizedException

val EventQueueKey = AttributeKey<EventQueue>("EventQueue")
val RateLimiterKey = AttributeKey<RateLimiter>("RateLimiter")
val DeviceAuthKey = AttributeKey<DeviceAuth>("DeviceAuth")
val AiToggleKey = AttributeKey<AiAnalysisToggle>("AiAnalysisToggle")
val AnalysisServiceKey = AttributeKey<AnalysisService>("AnalysisService")
val TokenBudgetKey = AttributeKey<TokenBudget>("TokenBudget")
val AdminPasswordAuthKey = AttributeKey<AdminPasswordAuth>("AdminPasswordAuth")
val AdminSessionStoreKey = AttributeKey<AdminSessionStore>("AdminSessionStore")
val LoginRateLimiterKey = AttributeKey<LoginRateLimiter>("LoginRateLimiter")

@Serializable
data class ErrorMessage(val error: String)

fun main() {
    embeddedServer(Netty, port = System.getenv("PORT")?.toIntOrNull() ?: 8080, host = "0.0.0.0") {
        module()
    }.start(wait = true)
}

fun Application.module(
    testing: Boolean = false,
    eventQueue: EventQueue = PostgresEventQueue(),
    rateLimiter: RateLimiter = RateLimiter(),
    deviceAuth: DeviceAuth = DeviceAuth.fromEnv(testing = testing),
    aiToggle: AiAnalysisToggle = AiAnalysisToggle(),
    llmProvider: LlmProvider? = null,
    tokenBudget: TokenBudget = TokenBudget(),
    startAnalysisWorker: Boolean = !testing,
    apkStorage: ApkStorage = FileApkStorage.fromEnv(testing = testing),
    mailSender: MailSender = if (testing) RecordingMailSender() else SmtpMailSender.fromEnv(),
    messengerSender: MessengerSender = if (testing) {
        DisabledMessengerSender()
    } else {
        TelegramMessengerSender.fromEnv()
    },
    publicBaseUrl: String = DistributionService.publicBaseUrlFromEnv().ifBlank {
        if (testing) "http://localhost:8080" else ""
    },
    distributionService: DistributionService? = null,
    adminPasswordAuth: AdminPasswordAuth = if (testing) {
        AdminPasswordAuth(null) // fail-closed по умолчанию в тестах
    } else {
        AdminPasswordAuth.fromEnv()
    },
    adminSessionStore: AdminSessionStore = AdminSessionStore(),
    loginRateLimiter: LoginRateLimiter = LoginRateLimiter(),
) {
    install(CallLogging) {
        level = Level.INFO
    }
    install(ContentNegotiation) {
        json(
            Json {
                prettyPrint = true
                ignoreUnknownKeys = true
                encodeDefaults = true
            },
        )
    }
    configureBodySizeLimit()
    install(StatusPages) {
        exception<IllegalArgumentException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorMessage(cause.message ?: "bad request"))
        }
        exception<NoSuchElementException> { call, cause ->
            call.respond(HttpStatusCode.NotFound, ErrorMessage(cause.message ?: "not found"))
        }
        exception<TooManyRequestsException> { call, cause ->
            call.respond(HttpStatusCode.TooManyRequests, ErrorMessage(cause.message ?: "rate limit"))
        }
        exception<ForbiddenException> { call, cause ->
            call.respond(HttpStatusCode.Forbidden, ErrorMessage(cause.message ?: "forbidden"))
        }
        exception<UnauthorizedException> { call, cause ->
            call.respond(HttpStatusCode.Unauthorized, ErrorMessage(cause.message ?: "unauthorized"))
        }
        exception<ServiceUnavailableException> { call, cause ->
            call.respond(HttpStatusCode.ServiceUnavailable, ErrorMessage(cause.message ?: "unavailable"))
        }
        exception<Throwable> { call, cause ->
            call.application.environment.log.error("Unhandled error", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorMessage(cause.message ?: "internal error"))
        }
    }

    val provider = llmProvider ?: if (testing) {
        MockLlmProvider()
    } else {
        runCatching { LlmProviderFactory.createFromEnv() }
            .getOrElse {
                environment.log.warn(
                    "LLM провайдер недоступен ({}), используем mock до настройки ключей",
                    it.message,
                )
                MockLlmProvider()
            }
    }
    val budget = tokenBudget
    val gateway = SafeLlmGateway(
        provider = provider,
        toggle = aiToggle,
        budget = budget,
        cache = AnalysisCache(),
    )
    val analysisService = AnalysisService(gateway = gateway, toggle = aiToggle)

    val distribution = distributionService ?: DistributionService(
        storage = apkStorage,
        mailSender = mailSender,
        publicBaseUrl = publicBaseUrl,
        messengerSender = messengerSender,
    )

    attributes.put(EventQueueKey, eventQueue)
    attributes.put(RateLimiterKey, rateLimiter)
    attributes.put(DeviceAuthKey, deviceAuth)
    attributes.put(AiToggleKey, aiToggle)
    attributes.put(AnalysisServiceKey, analysisService)
    attributes.put(TokenBudgetKey, budget)
    attributes.put(DistributionServiceKey, distribution)
    attributes.put(AdminPasswordAuthKey, adminPasswordAuth)
    attributes.put(AdminSessionStoreKey, adminSessionStore)
    attributes.put(LoginRateLimiterKey, loginRateLimiter)

    if (!testing) {
        val shared = System.getenv("DEVICE_SHARED_KEY").orEmpty().isNotBlank()
        val listed = System.getenv("DEVICE_ALLOWED_TOKENS").orEmpty().isNotBlank()
        if (!shared && !listed) {
            environment.log.error(
                "DEVICE_SHARED_KEY / DEVICE_ALLOWED_TOKENS не заданы — все ingest-запросы будут отклонены (401)",
            )
        }
        if (mailSender is NoopMailSender) {
            environment.log.warn("SMTP не настроен (SMTP_HOST/SMTP_FROM) — рассылка инвайтов недоступна")
        }
        if (!adminPasswordAuth.isConfigured()) {
            environment.log.warn(
                "ADMIN_PASSWORD_HASH не задан — экран настроек тоглов закрыт (fail-closed). " +
                    "Задайте пароль: server/scripts/set-admin-password.sh",
            )
        }
        if (!messengerSender.enabled) {
            environment.log.info(
                "Раздача через мессенджер выключена (MESSENGER_DISTRIBUTION_ENABLED!=true)",
            )
        } else if (!messengerSender.configured) {
            environment.log.warn(
                "Мессенджер включён, но не настроен (провайдер={}, нет токена) — отправка недоступна",
                messengerSender.provider,
            )
        } else {
            environment.log.info("Раздача через мессенджер активна (провайдер={})", messengerSender.provider)
        }
    }

    if (testing) {
        System.setProperty("app.observer.testing", "true")
    }
    DatabaseFactory.init(testing = testing)

    if (startAnalysisWorker) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        AnalysisWorker(analysisService, aiToggle).start(scope)
    }

    routing {
        healthRoutes()
        configRoutes()
        toggleRoutes()
        sessionRoutes()
        testRunRoutes()
        analysisRoutes()
        adminRoutes()
        distributionPublicRoutes()
        distributionAdminRoutes()
    }
}
