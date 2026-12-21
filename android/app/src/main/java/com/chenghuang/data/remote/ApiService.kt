package com.chenghuang.data.remote

import com.chenghuang.data.model.AttachmentsResponse
import com.chenghuang.data.model.CalendarHighlights
import com.chenghuang.data.model.CalendarResponse
import com.chenghuang.data.model.CategoriesResponse
import com.chenghuang.data.model.Category
import com.chenghuang.data.model.CategoryRequest
import com.chenghuang.data.model.ChangePasswordRequest
import com.chenghuang.data.model.CompleteRequest
import com.chenghuang.data.model.EventItem
import com.chenghuang.data.model.EventPayload
import com.chenghuang.data.model.EventsResponse
import com.chenghuang.data.model.HolidaysResponse
import com.chenghuang.data.model.LoginRequest
import com.chenghuang.data.model.NotifySettings
import com.chenghuang.data.model.SimpleResponse
import com.chenghuang.data.model.TimelineResponse
import com.chenghuang.data.model.UserEnvelope
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {
    @POST("auth/login")
    suspend fun login(@Body body: LoginRequest): UserEnvelope

    @GET("auth/me")
    suspend fun me(): UserEnvelope

    @POST("auth/logout")
    suspend fun logout(): SimpleResponse

    @PUT("auth/password")
    suspend fun changePassword(@Body body: ChangePasswordRequest): SimpleResponse

    @GET("timeline")
    suspend fun timeline(
        @Query("q") q: String?,
        @Query("category_id") categoryId: String?,
        @Query("page") page: Int,
        @Query("page_size") pageSize: Int,
    ): TimelineResponse

    @GET("events")
    suspend fun events(): EventsResponse

    @GET("events/{id}")
    suspend fun getEvent(@Path("id") id: String): EventItem

    @POST("events")
    suspend fun createEvent(@Body body: EventPayload): EventItem

    @PUT("events/{id}")
    suspend fun updateEvent(@Path("id") id: String, @Body body: EventPayload): EventItem

    @DELETE("events/{id}")
    suspend fun deleteEvent(@Path("id") id: String): SimpleResponse

    @POST("events/{id}/complete")
    suspend fun completeEvent(@Path("id") id: String, @Body body: CompleteRequest): EventItem

    @Multipart
    @POST("events/{id}/attachments")
    suspend fun uploadAttachments(
        @Path("id") id: String,
        @Part files: List<MultipartBody.Part>,
    ): AttachmentsResponse

    @DELETE("events/{id}/attachments/{attachmentId}")
    suspend fun deleteAttachment(
        @Path("id") id: String,
        @Path("attachmentId") attachmentId: String,
    ): SimpleResponse

    @GET("categories")
    suspend fun categories(): CategoriesResponse

    @POST("categories")
    suspend fun createCategory(@Body body: CategoryRequest): Category

    @PUT("categories/{id}")
    suspend fun updateCategory(@Path("id") id: String, @Body body: CategoryRequest): Category

    @DELETE("categories/{id}")
    suspend fun deleteCategory(@Path("id") id: String): SimpleResponse

    @GET("calendar")
    suspend fun calendar(@Query("year") year: Int, @Query("month") month: Int): CalendarResponse

    @GET("holidays")
    suspend fun holidays(@Query("year") year: Int): HolidaysResponse

    @GET("holidays/upcoming")
    suspend fun upcomingHolidays(): CalendarHighlights

    @GET("settings/notify")
    suspend fun notifySettings(): NotifySettings
}
