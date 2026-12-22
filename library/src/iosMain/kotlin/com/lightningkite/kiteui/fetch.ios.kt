

package com.lightningkite.kiteui

import com.lightningkite.kiteui.reactive.*
import com.lightningkite.reactive.context.*
import com.lightningkite.reactive.core.*
import com.lightningkite.reactive.extensions.*
import com.lightningkite.reactive.lensing.*
import com.lightningkite.readable.*
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import io.ktor.client.plugins.*
import io.ktor.client.plugins.cache.*
import io.ktor.client.plugins.cache.storage.*
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.util.*
import io.ktor.websocket.*
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.cinterop.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ClosedReceiveChannelException
import platform.Foundation.*
import platform.UniformTypeIdentifiers.*
import platform.posix.memcpy
import kotlin.coroutines.resumeWithException

// by Claude
private val fetchLog = LogRoot.tag("fetch")

public val client: HttpClient = HttpClient {
    install(WebSockets)
    install(UserAgent) {
        agent = Platform.userAgent
    }
    // Uses Ktor's default in-memory cache storage. Responses are therefore not retained across app
    // launches; a disk-backed CacheStorage has never been written for iOS.
    install(HttpCache)
    install(HttpCookies) { storage = nativeCookies }
}

internal actual object PlatformHttpFetcher : HttpFetcher {
    actual override suspend fun fetch(
        url: String,
        method: HttpMethod,
        headers: HttpHeaders,
        body: RequestBody?,
        onUploadProgress: ProgressCallback?,
        onDownloadProgress: ProgressCallback?,
        webIncludeCredentials: Boolean,
    ): RequestResponse {
        return ioThenMain {
            try {
                fetchLog.log("-> $method $url")
                val response = run {
                    client.request(url) {
                        this.method = when (method) {
                            HttpMethod.GET -> io.ktor.http.HttpMethod.Get
                            HttpMethod.POST -> io.ktor.http.HttpMethod.Post
                            HttpMethod.PUT -> io.ktor.http.HttpMethod.Put
                            HttpMethod.PATCH -> io.ktor.http.HttpMethod.Patch
                            HttpMethod.DELETE -> io.ktor.http.HttpMethod.Delete
                            HttpMethod.HEAD -> io.ktor.http.HttpMethod.Head
                        }
                        headers { headers.map.forEach { it.value.forEach { v -> append(it.key, v) } } }
                        when (body) {
                            is RequestBodyBlob -> {
                                contentType(ContentType.parse(body.content.type))
                                setBody(body.content.data.toByteArray())
                            }

                            is RequestBodyFile -> {
                                // 1. Resolve the UTType just like before
                                val type = body.content.suggestedType
                                    ?: (body.content.provider.registeredContentTypes.firstOrNull() as? UTType)
                                    ?: UTTypeData

                                // 2. FIX: Fallback to octet-stream instead of throwing an Exception
                                val mimeString = type.preferredMIMEType ?: "application/octet-stream"
                                contentType(ContentType.parse(mimeString))

                                val fileData = suspendCoroutine { continuation ->
                                    body.content.provider.loadDataRepresentationForContentType(type) { data, error ->
                                        if (error != null) {
                                            // If the specific type fails, sometimes falling back to UTTypeData works
                                            if (type != UTTypeData) {
                                                body.content.provider.loadDataRepresentationForContentType(UTTypeData) { data2, error2 ->
                                                    if(error2 != null) {
                                                        continuation.resumeWithException(Exception(error2.description))
                                                    } else {
                                                        val rawData = data2?.toByteArray() ?: throw Exception("Data is null")
                                                        continuation.resume(rawData)
                                                    }
                                                }
                                            } else {
                                                continuation.resumeWithException(Exception(error.description))
                                            }
                                        } else {
                                            val rawData = data?.toByteArray() ?: throw Exception("Data is null")
                                            continuation.resume(rawData)
                                        }
                                    }
                                }
                                setBody(fileData)
                            }

                            is RequestBodyText -> {
                                contentType(ContentType.parse(body.type))
                                setBody(body.content)
                            }

                            null -> {}
                        }
                        onUploadProgress?.let {
                            onUpload { a, b ->
                                withContext(Dispatchers.Main) {
                                    it(a, b ?: -1)
                                }
                            }
                        }
                        onDownloadProgress?.let {
                            onDownload { a, b ->
                                withContext(Dispatchers.Main) {
                                    it(a, b ?: -1)
                                }
                            }
                        }
                    }
                }

                fetchLog.log("<- $method $url ${response.status}")
                RequestResponse(response)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fetchLog.log("<X $method $url ${e::class.simpleName}: ${e.message}")
                throw classifyFetchFailure(e)
            }
        }
    }

    actual override fun webSocket(url: String): WebSocket = WebSocketWrapper(url)
}

/**
 * NSURLError codes for refusals iOS makes on policy grounds. App Transport Security accounts for the
 * first; the rest are certificates the system declined to accept. All are grouped as blocked because
 * the verdict is reached before any traffic is exchanged and is identical on every attempt.
 */
private val blockedUrlErrorCodes: Set<Long> = setOf(
    NSURLErrorAppTransportSecurityRequiresSecureConnection,
    NSURLErrorSecureConnectionFailed,
    NSURLErrorServerCertificateHasBadDate,
    NSURLErrorServerCertificateUntrusted,
    NSURLErrorServerCertificateHasUnknownRoot,
    NSURLErrorServerCertificateNotYetValid,
    NSURLErrorClientCertificateRejected,
    NSURLErrorClientCertificateRequired,
)

/**
 * Sorts a failed request into one the network might yet satisfy and one iOS has decided against.
 *
 * Ktor wraps engine failures at varying depths, so the whole cause chain is searched for the Darwin
 * engine's exception, which carries the NSError the system actually produced.
 */
private fun classifyFetchFailure(e: Exception): FetchException {
    val nsError = generateSequence<Throwable>(e) { it.cause }.take(10)
        .filterIsInstance<DarwinHttpRequestException>().firstOrNull()?.origin
    return if (nsError != null && nsError.domain == NSURLErrorDomain && nsError.code in blockedUrlErrorCodes)
        RequestBlockedException("iOS refused the request: ${nsError.localizedDescription}", e)
    else ConnectionException("Network request failed", e)
}

public actual fun HttpHeaders(map: Map<String, List<String>>): HttpHeaders =
    HttpHeaders(map.mapKeysTo(HashMap<String, List<String>>()) { it.key.lowercase() })

// Claude: internal, or a MutableMap argument would pick this over HttpHeaders(Map), skipping the lowercasing.
public actual class HttpHeaders internal constructor(public val map: MutableMap<String, List<String>>) {
    public actual fun append(name: String, value: String): Unit {
        map[name.lowercase()] = (map[name.lowercase()] ?: listOf()) + value
    }

    public actual fun remove(name: String): Unit {
        map.remove(name.lowercase())
    }

    public actual fun get(name: String): String? = map[name.lowercase()]?.joinToString(",")
    public actual fun has(name: String): Boolean = map.containsKey(name.lowercase())
    public actual fun set(name: String, value: String): Unit {
        map[name.lowercase()] = listOf(value)
    }

    public actual fun copy(): HttpHeaders = HttpHeaders(map.toMutableMap())
    public actual fun toMap(): Map<String, List<String>> = map.toMap()
}

public actual class RequestResponse(public val wraps: HttpResponse) {
    public actual val status: Short get() = wraps.status.value.toShort()
    public actual val ok: Boolean get() = wraps.status.isSuccess()
    public actual suspend fun text(): String = ioThenMain {
        try {
            wraps.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ConnectionException("Reading body failed", e)
        }
    }

    public actual suspend fun blob(): Blob = ioThenMain {
        try {
            wraps.body<ByteArray>()
                .let { Blob(it.toNSData(), wraps.contentType()?.toString() ?: "application/octet-stream") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw ConnectionException("Reading body failed", e)
        }
    }

    public actual val headers: HttpHeaders get() = HttpHeaders(wraps.headers.toMap())
}

@Suppress("ACTUAL_WITHOUT_EXPECT")
public class WebSocketWrapper(public val url: String) : WebSocket {
    /**
     * The close this socket has been asked to perform, handed to the coroutine that owns the
     * session.
     *
     * Buffered and dropping later requests rather than a rendezvous channel: [close] cannot suspend,
     * so on a rendezvous channel `trySend` fails unless that coroutine happens to be parked on a
     * receive at that instant — and it is not yet parked while the `onOpen` handlers are running, so
     * closing a socket as soon as it connects did nothing at all. The first request is the one that
     * counts; a second close has nothing left to say.
     */
    public val closeReason: Channel<CloseReason> = Channel<CloseReason>(1, BufferOverflow.DROP_LATEST)

    /**
     * Frames waiting for the socket to be ready for them. Unbounded because [send] cannot suspend:
     * with a bounded buffer `trySend` discards whatever overflows it, so a caller that sends faster
     * than the socket drains loses messages and is never told.
     */
    public val sending: Channel<Frame> = Channel<Frame>(Channel.UNLIMITED)
    public var stayOn: Boolean = true
    public val onOpen: MutableList<() -> Unit> = ArrayList<() -> Unit>()

    init {
        onOpen.add { assertMainThread() }
    }

    public val onClose: MutableList<(Short) -> Unit> = ArrayList<(Short) -> Unit>()

    init {
        onClose.add { assertMainThread() }
    }

    public val onMessage: MutableList<(String) -> Unit> = ArrayList<(String) -> Unit>()

    init {
        onMessage.add { assertMainThread() }
    }

    public val onBinaryMessage: MutableList<(Blob) -> Unit> = ArrayList<(Blob) -> Unit>()

    init {
        onBinaryMessage.add { assertMainThread() }
    }

    // Main thread only, like the callbacks.
    private var opened = false
    private var closeReported = false

    private fun reportClose(code: Short) {
        if (closeReported) return
        closeReported = true
        onClose.forEach { it(code) }
    }

    private val connection: Job

    init {
        @Suppress("OPT_IN_USAGE")
        connection = AppScope.launch(Dispatchers.IO) {
            try {
                client.webSocket(url) {
                    withContext(Dispatchers.Main) {
                        opened = true
                        onOpen.forEach { it() }
                    }
                    launch {
                        try {
                            while (stayOn) {
                                send(sending.receive())
                            }
                        } catch (e: ClosedReceiveChannelException) {
                        }
                    }
                    launch {
                        // Only asks the session to close; the one report of it happens below, so that a
                        // close this client began and one the server began are told the same way.
                        try {
                            close(this@WebSocketWrapper.closeReason.receive())
                        } catch (e: ClosedReceiveChannelException) {
                        }
                    }
                    while (stayOn) {
                        try {
                            when (val x = incoming.receive()) {
                                is Frame.Binary -> {
                                    val data = Blob(x.data.toNSData(), "application/octet-stream")
                                    withContext(Dispatchers.Main) {
                                        onBinaryMessage.forEach { it(data) }
                                    }
                                }

                                is Frame.Text -> {
                                    val text = x.readText()
                                    withContext(Dispatchers.Main) {
                                        onMessage.forEach { it(text) }
                                    }
                                }

                                is Frame.Close -> break

                                else -> {}
                            }
                        } catch (e: ClosedReceiveChannelException) {
                            break
                        }
                    }
                    // The session's own `closeReason`, not this wrapper's channel of the same name.
                    // Ktor's session performs the closing handshake itself and never hands the Close
                    // frame to `incoming`, so the code is read here rather than in the loop above. It is
                    // the code both peers settled on: a close this client asked for comes back echoed.
                    // Null only when the connection ended without a handshake at all.
                    val code = closeReason.await()?.code ?: 0
                    withContext(Dispatchers.Main) {
                        reportClose(code)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch(e: Exception) {
                // The exception's own message includes the URL, whose query often carries an access token.
                val reason = if (e is DarwinHttpRequestException) e.origin.localizedDescription else e.message
                fetchLog.log("WebSocket connection failed: ${e::class.simpleName}: $reason")
                withContext(Dispatchers.Main) {
                    reportClose(0)
                }
            }
        }
    }

    override fun close(code: Short, reason: String) {
        stayOn = false
        if (opened) {
            closeReason.trySend(CloseReason(code, reason))
        } else {
            // As a browser does for close() while CONNECTING: abandon the handshake and report an
            // abnormal close now, rather than let the attempt run on and report its own end later.
            connection.cancel()
            AppScope.launch(Dispatchers.Main) { reportClose(1006) }
        }
    }

    override fun send(data: String) {
        sending.trySend(Frame.Text(data))
    }

    override fun send(data: Blob) {
        sending.trySend(Frame.Binary(true, data.data.toByteArray()))
    }

    override fun onOpen(action: () -> Unit) {
        onOpen.add(action)
    }

    override fun onMessage(action: (String) -> Unit) {
        onMessage.add(action)
    }

    override fun onBinaryMessage(action: (Blob) -> Unit) {
        onBinaryMessage.add(action)
    }

    override fun onClose(action: (Short) -> Unit) {
        onClose.add(action)
    }
}

public actual class Blob(public val data: NSData, public val type: String = "application/octet-stream")
public actual class FileReference(public val provider: NSItemProvider, public val suggestedType: UTType? = null)

@OptIn(ExperimentalForeignApi::class)
public actual fun createFileReferenceFromBytes(bytes: ByteArray, mimeType: String, fileName: String): FileReference {
    val nsData = bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.toULong())
    }
    val utType = UTType.typeWithMIMEType(mimeType) ?: UTTypeData
    val provider = NSItemProvider(item = nsData, typeIdentifier = utType.identifier)
    provider.suggestedName = fileName
    return FileReference(provider, utType)
}


public actual fun Blob.mimeType(): String = type
public actual fun FileReference.mimeType(): String {
    // 1. Try the explicit suggested type
    // 2. Fallback to the first registered type in the provider
    // 3. Fallback to generic Data type
    val type = suggestedType
        ?: (provider.registeredContentTypes.firstOrNull() as? UTType)
        ?: UTTypeData

    return type.preferredMIMEType ?: "application/octet-stream"
}
public actual fun FileReference.fileName(): String {
    val type = suggestedType
        ?: (provider.registeredContentTypes.firstOrNull() as? UTType)
        ?: UTTypeData

    val extension = type.preferredFilenameExtension ?: ""

    // 1. Try the system suggested name
    // 2. If null, create a unique one using a timestamp
    val name = provider.suggestedName ?: run {
        val timestamp = NSDate().timeIntervalSince1970.toLong()
        "file_$timestamp"
    }

    return if (extension.isNotBlank()) {
        "$name.$extension"
    } else {
        name
    }
}

public fun String.nsdata(): NSData? =
    NSString.create(string = this).dataUsingEncoding(NSUTF8StringEncoding)

public fun NSData.string(): String? =
    NSString.create(data = this, encoding = NSUTF8StringEncoding)?.toString()


public fun ByteArray.toNSData(): NSData = memScoped {
    NSData.create(
        bytes = allocArrayOf(this@toNSData),
        length = this@toNSData.size.toULong()
    )
}


public fun NSData.toByteArray(): ByteArray = ByteArray(this@toByteArray.length.toInt()).apply {
    usePinned {
        memcpy(it.addressOf(0), this@toByteArray.bytes, this@toByteArray.length)
    }
}

public actual fun Blob.bytes(): Long = this.data.length.toLong()
public actual suspend fun Blob.toByteArray(): ByteArray = this.data.toByteArray()
public actual fun FileReference.bytes(): Long = -1L

//actual suspend fun Blob.byteArray(): ByteArray = data.toByteArray()
//actual suspend fun FileReference.byteArray(): ByteArray {
//    val mime = suggestedType
//        ?: (provider.registeredContentTypes.firstOrNull() as? UTType ?: UTTypeData)
//    // Type is dyn.age8u (null)
//    return suspendCoroutine {
//        provider.loadDataRepresentationForContentType(mime) { data, error ->
//            if (error != null) throw Exception(error.description)
//            val rawData = data?.toByteArray() ?: throw Exception("Data is null")
//            it.resume(rawData)
//        }
//    }
//}

public actual suspend fun Blob.text(): String = data.string()!!
public actual suspend fun FileReference.text(): String {
    val mime = suggestedType
        ?: (provider.registeredContentTypes.firstOrNull() as? UTType ?: UTTypeData)
    // Type is dyn.age8u (null)
    return suspendCoroutine {
        provider.loadDataRepresentationForContentType(mime) { data, error ->
            if (error != null) throw Exception(error.description)
            val rawData = data?.string() ?: throw Exception("Data is null")
            it.resume(rawData)
        }
    }
}

public actual fun String.toBlob(contentType: String): Blob = Blob(this.nsdata()!!, contentType)
public actual fun ByteArray.toBlob(contentType: String): Blob = Blob(this.toNSData(), contentType)