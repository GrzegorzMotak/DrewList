package pl.motak.zamowienia.remote

import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class TaskListDto(val id: String, val title: String?, val updated: String?)
data class TaskListsResponse(val items: List<TaskListDto>?, val nextPageToken: String?)

data class TaskDto(
    val id: String,
    val title: String?,
    val notes: String?,
    val status: String?,
    val due: String?,
    val completed: String?,
    val updated: String?,
    val deleted: Boolean?,
    val hidden: Boolean?,
    val parent: String?,
)
data class TasksResponse(val items: List<TaskDto>?, val nextPageToken: String?)

data class UserInfo(val email: String?)

/** Tylko pola zapisywane lokalnie (mniej danych). */
const val TASK_FIELDS = "nextPageToken,items(id,title,notes,status,due,completed,updated,deleted,hidden,parent)"

/** Google Tasks REST API v1 */
interface TasksApi {
    @GET("tasks/v1/users/@me/lists")
    suspend fun lists(@Query("maxResults") max: Int = 100, @Query("pageToken") pageToken: String? = null): TaskListsResponse

    @POST("tasks/v1/users/@me/lists")
    suspend fun createList(@Body body: JsonObject): TaskListDto

    @GET("tasks/v1/lists/{list}/tasks")
    suspend fun tasks(
        @Path("list") listId: String,
        @Query("pageToken") pageToken: String? = null,
        @Query("maxResults") max: Int = 100,
        @Query("showCompleted") showCompleted: Boolean = true,
        @Query("showHidden") showHidden: Boolean = true,
        @Query("showDeleted") showDeleted: Boolean = false,
        @Query("updatedMin") updatedMin: String? = null,
        @Query("completedMin") completedMin: String? = null,
        @Query("fields") fields: String? = TASK_FIELDS,
    ): TasksResponse

    @POST("tasks/v1/lists/{list}/tasks")
    suspend fun insert(@Path("list") listId: String, @Body body: JsonObject): TaskDto

    @PATCH("tasks/v1/lists/{list}/tasks/{task}")
    suspend fun patch(@Path("list") listId: String, @Path("task") taskId: String, @Body body: JsonObject): TaskDto

    @DELETE("tasks/v1/lists/{list}/tasks/{task}")
    suspend fun delete(@Path("list") listId: String, @Path("task") taskId: String): Response<ResponseBody>

    @GET("oauth2/v3/userinfo")
    suspend fun userInfo(): UserInfo

    companion object {
        fun create(accessToken: String): TasksApi {
            val client = OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $accessToken").build())
                }
                .build()
            // serializeNulls: pozwala wysłać "completed": null przy przywracaniu zadania
            val gson = GsonBuilder().serializeNulls().create()
            return Retrofit.Builder()
                .baseUrl("https://www.googleapis.com/")
                .client(client)
                .addConverterFactory(GsonConverterFactory.create(gson))
                .build()
                .create(TasksApi::class.java)
        }
    }
}
