package dev.pulse.app

import kotlinx.serialization.*
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.Response
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.*
import java.util.concurrent.TimeUnit

@Serializable internal data class HealthDto(val status:String)
@Serializable internal data class ServerDto(val id:String,val status:String)
@Serializable internal data class TargetDto(@SerialName("target_id") val id:String)
@Serializable internal data class PointDto(val timestamp:String,val value:Double?,val unit:String)
@Serializable internal data class SeriesDto(val metric:String,val points:List<PointDto>)
@Serializable internal data class MetricsDto(@SerialName("server_id") val id:String,val window:String,val series:List<SeriesDto>, @SerialName("window_end") val windowEnd:String?=null)
@Serializable internal data class ErrorDto(val code:String,val message:String,@SerialName("request_id") val requestId:String)
internal interface PulseApi {
    @GET("v1/incidents/{id}/diagnosis") suspend fun previousDiagnosis(@Path("id") id:String):DiagnosisDto
    @POST("v1/incidents/{id}/diagnosis") suspend fun analyze(@Path("id") id:String):DiagnosisDto
    @GET("v1/incidents") suspend fun incidents(@Query("limit") limit:Int):Response<List<IncidentDto>>
    @POST("v1/incidents/{id}/ack") suspend fun acknowledge(@Path("id") id:String,@Header("Authorization") bearer:String?):IncidentDto
    @GET("health") suspend fun health():HealthDto
    @GET("v1/servers") suspend fun servers():List<ServerDto>
    @POST("v1/servers") suspend fun register(@Body target:TargetDto):ServerDto
    @GET("v1/servers/{id}/metrics") suspend fun metrics(@Path("id") id:String,@Query("window") window:String):MetricsDto
}
internal const val DIAGNOSIS_TIMEOUT_MS = 60000L
internal val json = Json { ignoreUnknownKeys = true }
internal fun api(url:String, timeoutMs:Long=12000, credential:()->String?={null}):PulseApi {
    val client=OkHttpClient.Builder().connectTimeout(minOf(3000L,timeoutMs),TimeUnit.MILLISECONDS)
        .readTimeout(timeoutMs,TimeUnit.MILLISECONDS).callTimeout(timeoutMs,TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .addInterceptor { chain ->
            val request=chain.request()
            val token=if(request.header("Authorization")==null) credential() else null
            val authenticated=if(token!=null) request.newBuilder().header("Authorization","Bearer "+token).build() else request
            chain.proceed(authenticated)
        }.build()
    return Retrofit.Builder().baseUrl(url).client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build().create(PulseApi::class.java)
}
