package com.example.sixtern.util

import com.example.sixtern.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Pengirim OTP lewat EmailJS (https://www.emailjs.com) tanpa library tambahan.
 *
 * Kredensial dibaca dari BuildConfig yang diisi via local.properties (tidak
 * ikut repo): EMAILJS_SERVICE_ID, EMAILJS_TEMPLATE_ID, EMAILJS_PUBLIC_KEY.
 * Template EmailJS minimal memakai variabel: {{to_email}}, {{to_name}},
 * {{otp_code}}, {{app_name}}, {{valid_minutes}}.
 */
object EmailOtpSender {

    const val APP_NAME = "SixTern"
    const val VALID_MINUTES = 10

    private const val ENDPOINT = "https://api.emailjs.com/api/v1.0/email/send"

    /** True bila ketiga kredensial EmailJS sudah diisi di local.properties. */
    fun isConfigured(): Boolean =
        BuildConfig.EMAILJS_SERVICE_ID.isNotBlank() &&
            BuildConfig.EMAILJS_TEMPLATE_ID.isNotBlank() &&
            BuildConfig.EMAILJS_PUBLIC_KEY.isNotBlank()

    /**
     * Kirim kode OTP ke email tujuan.
     * Melempar IllegalStateException berisi kode/pesan siap diterjemahkan UI
     * bila konfigurasi kosong atau EmailJS menolak permintaan.
     */
    suspend fun sendOtp(toEmail: String, toName: String, code: String) =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) throw IllegalStateException("EMAILJS_NOT_CONFIGURED")
            val payload = JSONObject().apply {
                put("service_id", BuildConfig.EMAILJS_SERVICE_ID)
                put("template_id", BuildConfig.EMAILJS_TEMPLATE_ID)
                put("user_id", BuildConfig.EMAILJS_PUBLIC_KEY)
                // EmailJS mewajibkan private key untuk request non-browser.
                if (BuildConfig.EMAILJS_PRIVATE_KEY.isNotBlank()) {
                    put("accessToken", BuildConfig.EMAILJS_PRIVATE_KEY)
                }
                put(
                    "template_params",
                    JSONObject().apply {
                        put("to_email", toEmail)
                        put("to_name", toName)
                        put("otp_code", code)
                        put("app_name", APP_NAME)
                        put("valid_minutes", VALID_MINUTES)
                    }
                )
            }
            val conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }
            try {
                conn.outputStream.use { it.write(payload.toString().toByteArray()) }
                val status = conn.responseCode
                val body = (if (status in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()
                    ?.use(BufferedReader::readText)
                    .orEmpty()
                if (status !in 200..299) {
                    android.util.Log.w("EmailOtpSender", "EmailJS gagal $status: $body")
                    throw IllegalStateException("EmailJS $status: ${body.take(160)}")
                }
            } finally {
                conn.disconnect()
            }
        }
}
