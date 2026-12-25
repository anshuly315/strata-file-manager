package app.strata.net

import okhttp3.internal.tls.OkHostnameVerifier
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Decides whether a server's certificate is accepted, for every kind of connection that has one.
 *
 * One the phone can verify always is. With [allowOwn], a home server's own certificate is trusted the first time and
 * remembered by its fingerprint ([remembered], told through [onFirst]); a different one later is refused, so nobody can
 * slip in between unnoticed. Without it, only what the phone can verify gets in.
 *
 * With [host], the certificate must also be made out to that name. Callers that check the name themselves leave it null.
 */
internal class OwnCertificate(
    private val allowOwn: Boolean,
    remembered: String,
    private val host: String? = null,
    private val onFirst: (String) -> Unit,
) : X509TrustManager {
    @Volatile private var known = remembered

    /** A certificate that differs from the remembered one, to name in the error. */
    @Volatile var mismatch: String? = null
        private set

    /** Whether the server got in by its remembered certificate rather than by one the phone can verify. */
    @Volatile var pinned = false
        private set

    /** Whether a server was turned away because the phone can't verify it and its own certificate isn't allowed. */
    @Volatile var stranger = false
        private set

    private val system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply { init(null as KeyStore?) }
        .trustManagers.filterIsInstance<X509TrustManager>().first()

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = system.checkClientTrusted(chain, authType)

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("The server showed no certificate")
        try {
            system.checkServerTrusted(chain, authType)
            if (host != null && !OkHostnameVerifier.verify(host, leaf)) throw CertificateException("The certificate is made out to another name than $host")
            stranger = false
            mismatch = null
            return
        } catch (e: CertificateException) {
            if (!allowOwn) { stranger = true; throw e }
            val print = fingerprint(leaf)
            when {
                known.isEmpty() -> { known = print; onFirst(print) }
                known != print -> { mismatch = print; throw CertificateException("The certificate changed") }
            }
            pinned = true
            mismatch = null
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers

    /** Why this server was refused, in plain words; null when the certificate wasn't the reason. */
    fun refusal(config: NetConfig): String? = mismatch?.let { seen ->
        "${config.host} now shows a different certificate ($seen) than the one remembered. " +
            "If you renewed it, edit the connection and tap \"Forget server certificate\". If not, someone may be intercepting the connection."
    } ?: if (!stranger) null else
        "The phone can't verify the certificate of ${config.host}, so nothing was sent. " +
            "If this is your own server, edit the connection and turn on \"Trust the server's own certificate\"."

    private fun fingerprint(cert: X509Certificate): String =
        "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(cert.encoded))
}
