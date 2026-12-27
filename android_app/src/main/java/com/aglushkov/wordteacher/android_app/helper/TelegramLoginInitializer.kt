package com.aglushkov.wordteacher.android_app.helper

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import com.aglushkov.wordteacher.android_app.R
import com.aglushkov.wordteacher.shared.general.resource.SimpleResourceRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.telegram.login.TelegramLogin
import java.security.MessageDigest

class TelegramLoginInitializer(
    private val context: Context,
) : SimpleResourceRepository<Unit, Unit>(canTryAgain = false) {
    private var redirectUri: Uri? = null

    override suspend fun loadInternal(arg: Unit) {
        val redirectHosts = mapOf(
            context.getString(R.string.telegram_redirect_sha256_1) to
                context.getString(R.string.telegram_redirect_host_1),
            context.getString(R.string.telegram_redirect_sha256_2) to
                context.getString(R.string.telegram_redirect_host_2),
            context.getString(R.string.telegram_redirect_sha256_3) to
                context.getString(R.string.telegram_redirect_host_3),
            context.getString(R.string.telegram_redirect_sha256_4) to
                context.getString(R.string.telegram_redirect_host_4),
        )
        val digest = MessageDigest.getInstance("SHA-256")
        val host = getAppSigningCertificates().firstNotNullOfOrNull { certificate ->
            val fingerprint = digest.digest(certificate.toByteArray())
                .joinToString(":") { "%02X".format(it) }
            redirectHosts[fingerprint]
        } ?: error("No Telegram redirect URI registered for the app signing certificate")
        val uri = Uri.parse("https://$host/tglogin")

        withContext(Dispatchers.Main) {
            TelegramLogin.init(
                clientId = context.getString(R.string.telegram_client_id),
                redirectUri = uri.toString(),
            )
            redirectUri = uri
        }
    }

    fun matchesRedirect(uri: Uri): Boolean {
        val expected = redirectUri ?: return false
        return uri.scheme == expected.scheme &&
            uri.encodedAuthority == expected.encodedAuthority &&
            uri.encodedPath == expected.encodedPath
    }

    @Suppress("DEPRECATION")
    private fun getAppSigningCertificates(): List<Signature> {
        val packageManager = context.packageManager
        val packageName = context.packageName
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = packageManager.getPackageInfo(
                packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            ).signingInfo ?: return emptyList()

            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners?.toList().orEmpty()
            } else {
                // Android lists the current certificate last after a key rotation.
                listOfNotNull(signingInfo.signingCertificateHistory?.lastOrNull())
            }
        } else {
            packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                .signatures?.toList().orEmpty()
        }
    }
}
