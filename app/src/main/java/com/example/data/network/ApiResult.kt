package com.example.data.network

import com.example.data.model.ApiErrorBody
import com.squareup.moshi.Moshi
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import retrofit2.Response

sealed class ApiResult<out T> {
  data class Success<T>(val data: T, val statusCode: Int) : ApiResult<T>()

  data class Error(
    val code: Int,
    val message: String,
    val fieldErrors: Map<String, List<String>> = emptyMap(),
    val retryAfterSeconds: Long? = null,
    val isNetworkError: Boolean = false,
  ) : ApiResult<Nothing>() {
    val isUnauthorized: Boolean get() = code == 401
    val isForbidden: Boolean get() = code == 403
    val isNotFound: Boolean get() = code == 404
    val isConflict: Boolean get() = code == 409
    val isValidation: Boolean get() = code == 422
    val isRateLimited: Boolean get() = code == 429

    fun firstFieldError(field: String): String? = fieldErrors[field]?.firstOrNull()

    fun summaryMessage(): String {
      val firstDetail = fieldErrors.values.firstOrNull()?.firstOrNull()
      return firstDetail ?: message
    }
  }
}

suspend fun <T> safeApiCall(
  moshi: Moshi,
  call: suspend () -> Response<T>,
): ApiResult<T> {
  return try {
    val response = call()
    if (response.isSuccessful) {
      val body = response.body()
      if (body != null) {
        ApiResult.Success(body, response.code())
      } else {
        ApiResult.Error(
          code = response.code(),
          message = "El servidor respondió sin contenido.",
        )
      }
    } else {
      parseErrorResponse(moshi, response)
    }
  } catch (e: UnknownHostException) {
    ApiResult.Error(
      code = 0,
      message = "No se pudo resolver el dominio del servidor. Verifica tu red o la configuración del servidor.",
      isNetworkError = true,
    )
  } catch (e: SocketTimeoutException) {
    ApiResult.Error(
      code = 0,
      message = "Tiempo de espera agotado al contactar al servidor.",
      isNetworkError = true,
    )
  } catch (e: SSLException) {
    ApiResult.Error(
      code = 0,
      message = "No se pudo validar el certificado HTTPS del servidor.",
      isNetworkError = true,
    )
  } catch (e: IOException) {
    ApiResult.Error(
      code = 0,
      message = "Sin conexión con el servidor. Intenta nuevamente.",
      isNetworkError = true,
    )
  } catch (e: Exception) {
    ApiResult.Error(
      code = -1,
      message = "Error inesperado al procesar la respuesta.",
    )
  }
}

suspend fun safeEmptyApiCall(
  moshi: Moshi,
  call: suspend () -> Response<Unit>,
): ApiResult<Unit> {
  return try {
    val response = call()
    if (response.isSuccessful) {
      ApiResult.Success(Unit, response.code())
    } else {
      parseErrorResponse(moshi, response)
    }
  } catch (e: IOException) {
    ApiResult.Error(
      code = 0,
      message = "Sin conexión con el servidor. La operación quedó pendiente.",
      isNetworkError = true,
    )
  } catch (e: Exception) {
    ApiResult.Error(
      code = -1,
      message = "Error inesperado al comunicar con el servidor.",
    )
  }
}

private fun <T> parseErrorResponse(moshi: Moshi, response: Response<T>): ApiResult.Error {
  val code = response.code()
  val retryAfter = response.headers()["Retry-After"]?.toLongOrNull()
  val rawError = try {
    response.errorBody()?.string()
  } catch (_: Exception) {
    null
  }
  val parsed = if (!rawError.isNullOrBlank()) {
    try {
      moshi.adapter(ApiErrorBody::class.java).fromJson(rawError)
    } catch (_: Exception) {
      null
    }
  } else {
    null
  }

  val fallbackMessage = when (code) {
    401 -> "Credenciales inválidas o sesión vencida."
    403 -> "Tu cuenta aún no está habilitada para esta acción."
    404 -> "El recurso solicitado no está disponible para tu cuenta."
    409 -> "El estado cambió en el servidor. Actualiza para continuar."
    415 -> "Formato de solicitud no compatible (se requiere JSON)."
    422 -> "Revisa los datos enviados."
    429 -> if (retryAfter != null) {
      "Demasiadas solicitudes. Espera ${retryAfter}s antes de reintentar."
    } else {
      "Demasiadas solicitudes. Espera unos segundos."
    }
    in 500..599 -> "El servidor no está disponible en este momento."
    else -> "No se pudo completar la solicitud (HTTP $code)."
  }

  return ApiResult.Error(
    code = code,
    message = parsed?.message?.takeIf { it.isNotBlank() } ?: fallbackMessage,
    fieldErrors = parsed?.errors ?: emptyMap(),
    retryAfterSeconds = retryAfter,
  )
}
