package com.example.data.network

import com.squareup.moshi.Moshi
import java.net.URI
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

object ApiUrlNormalizer {
  private val hostRegex = Regex("^[a-zA-Z0-9.-]+(:[0-9]{1,5})?$")

  /**
   * Normaliza un dominio o URL HTTPS a `https://<dominio>/api/v1/`.
   * Rechaza HTTP plano, credenciales embebidas o rutas no válidas.
   */
  fun normalizeToApiBaseUrl(rawInput: String): Result<String> {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) {
      return Result.failure(IllegalArgumentException("Ingresa un dominio HTTPS válido."))
    }

    val withScheme = when {
      trimmed.startsWith("https://", ignoreCase = true) -> trimmed
      trimmed.startsWith("http://", ignoreCase = true) ->
        return Result.failure(IllegalArgumentException("Solo se permiten conexiones HTTPS seguras."))
      else -> "https://$trimmed"
    }

    return try {
      val uri = URI(withScheme)
      if (!uri.scheme.equals("https", ignoreCase = true)) {
        return Result.failure(IllegalArgumentException("Solo se permiten conexiones HTTPS seguras."))
      }
      if (!uri.userInfo.isNullOrEmpty()) {
        return Result.failure(IllegalArgumentException("No incluyas credenciales en la URL."))
      }
      val host = uri.host ?: return Result.failure(IllegalArgumentException("Dominio inválido."))
      val portSuffix = if (uri.port != -1 && uri.port != 443) ":${uri.port}" else ""
      val authority = "$host$portSuffix"
      if (!hostRegex.matches(authority)) {
        return Result.failure(IllegalArgumentException("Formato de dominio inválido."))
      }
      Result.success("https://$authority/api/v1/")
    } catch (_: Exception) {
      Result.failure(IllegalArgumentException("No se pudo interpretar el dominio ingresado."))
    }
  }

  fun displayDomain(baseUrl: String): String {
    return baseUrl
      .removePrefix("https://")
      .removeSuffix("/api/v1/")
      .removeSuffix("/api/v1")
      .removeSuffix("/")
  }
}

class ApiClientFactory(
  private val tokenProvider: () -> String?,
) {
  val moshi: Moshi = Moshi.Builder().build()

  private val authInterceptor = Interceptor { chain ->
    val original = chain.request()
    val builder = original.newBuilder()
      .header("Accept", "application/json")

    // Enviar Bearer únicamente al origen API configurado y nunca en POST /sesion
    val isLoginPost = original.method == "POST" && original.url.encodedPath.endsWith("/api/v1/sesion")
    if (!isLoginPost) {
      val token = tokenProvider()
      if (!token.isNullOrBlank()) {
        builder.header("Authorization", "Bearer $token")
      }
    }

    chain.proceed(builder.build())
  }

  private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(15, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .retryOnConnectionFailure(true)
    .addInterceptor(authInterceptor)
    .build()

  @Volatile
  private var cachedBaseUrl: String? = null

  @Volatile
  private var cachedApi: TapLinkApi? = null

  fun apiFor(baseUrl: String): TapLinkApi {
    val existing = cachedApi
    if (existing != null && cachedBaseUrl == baseUrl) {
      return existing
    }
    synchronized(this) {
      val recheck = cachedApi
      if (recheck != null && cachedBaseUrl == baseUrl) {
        return recheck
      }
      val retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()
      val created = retrofit.create(TapLinkApi::class.java)
      cachedBaseUrl = baseUrl
      cachedApi = created
      return created
    }
  }

  companion object {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Garantiza JSON literal {"fcm_token":null} cuando fcmToken es null.
     */
    fun buildDispositivoRequestBody(fcmToken: String?): RequestBody {
      val json = JSONObject().apply {
        put("fcm_token", fcmToken ?: JSONObject.NULL)
      }
      return json.toString().toRequestBody(jsonMediaType)
    }
  }
}
