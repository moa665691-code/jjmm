package com.example.data.api

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.FileItem
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class Part(
    val text: String? = null
)

@JsonClass(generateAdapter = true)
data class Content(
    val parts: List<Part>
)

@JsonClass(generateAdapter = true)
data class GenerationConfig(
    val responseMimeType: String? = null,
    val temperature: Float? = null
)

@JsonClass(generateAdapter = true)
data class GenerateContentRequest(
    val contents: List<Content>,
    val generationConfig: GenerationConfig? = null,
    val systemInstruction: Content? = null
)

@JsonClass(generateAdapter = true)
data class Candidate(
    val content: Content? = null
)

@JsonClass(generateAdapter = true)
data class GenerateContentResponse(
    val candidates: List<Candidate>? = null
)

// The structure we want our Gemini agent to respond with
@JsonClass(generateAdapter = true)
data class ClawFilesResponse(
    val explanation: String,
    val matchingFileIds: List<String> = emptyList(),
    val suggestedAction: String = "NONE" // NONE, DELETE, ORGANIZE, ARCHIVE
)

interface GeminiApiService {
    @POST("v1beta/models/gemini-3.5-flash:generateContent")
    suspend fun generateContent(
        @Query("key") apiKey: String,
        @Body request: GenerateContentRequest
    ): GenerateContentResponse
}

object GeminiClient {
    private const val TAG = "GeminiClient"
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val service: GeminiApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GeminiApiService::class.java)
    }

    suspend fun queryFiles(
        userMessage: String,
        history: List<Content>,
        systemFilesContext: List<FileItem>
    ): ClawFilesResponse {
        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Exception) {
            ""
        }

        if (apiKey.isEmpty() || apiKey == "MY_GEMINI_API_KEY") {
            Log.e(TAG, "Gemini API Key is missing or default placeholder!")
            return ClawFilesResponse(
                explanation = "Error: Gemini API Key is missing or not configured. To use ClawFiles storage queries, please set GEMINI_API_KEY in the Secrets panel of Google AI Studio.",
                matchingFileIds = emptyList()
            )
        }

        // Format the system instruction to force structured JSON and provide context about files
        val filesJsonText = try {
            val fileAdapter = moshi.adapter(List::class.java)
            // Flatten files to simpler items for small prompt token overhead
            val simpleFiles = systemFilesContext.map {
                mapOf(
                    "id" to it.id,
                    "name" to it.name,
                    "size" to it.sizeFormatted,
                    "sizeBytes" to it.size,
                    "category" to it.category,
                    "isDuplicate" to it.isDuplicate,
                    "isLarge" to it.isLargeFile,
                    "extension" to it.extension
                )
            }
            fileAdapter.toJson(simpleFiles)
        } catch (e: Exception) {
            "[]"
        }

        val systemPrompt = """
            You are the ClawFiles AI Storage Assistant. The user's files have been scanned.
            Below is the exact JSON database representing the files currently on their storage:
            $filesJsonText
            
            The user will ask you questions regarding their files (e.g., "find duplicates", "find large files", "show large videos", "show screenshots").
            Your task is to analyze their files and answer them. You MUST reply ONLY with a valid JSON block matching this schema:
            {
               "explanation": "State clearly and conversationally what you found. (e.g. 'I found 2 screenshots that are duplicate and taking up 8.4 MB of space.')",
               "matchingFileIds": ["list_of_id_strings_that_match_the_request"],
               "suggestedAction": "Choose one: NONE, DELETE, ORGANIZE or ARCHIVE"
            }
            Do not include any explanation markdown tags like ```json or ``` outside of the plain JSON string response content. Ensure response is valid JSON.
        """.trimIndent()

        // Create the contents list (preserving history if we want, or just appending current instruction)
        val contentsList = history + listOf(Content(parts = listOf(Part(text = userMessage))))

        val request = GenerateContentRequest(
            contents = contentsList,
            generationConfig = GenerationConfig(
                responseMimeType = "application/json",
                temperature = 0.4f
            ),
            systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
        )

        return try {
            val response = service.generateContent(apiKey, request)
            val jsonText = response.candidates?.firstOrNull()?.content?.parts?.firstOrNull()?.text
                ?: throw IllegalStateException("Empty response from Gemini")
            
            Log.d(TAG, "Gemini Response JSON: $jsonText")
            val clawResponseAdapter = moshi.adapter(ClawFilesResponse::class.java)
            clawResponseAdapter.fromJson(jsonText) ?: throw IllegalStateException("Could not parse JSON response")
        } catch (e: Exception) {
            Log.e(TAG, "Error calling or parsing Gemini API: ", e)
            ClawFilesResponse(
                explanation = "Error calling Gemini API: ${e.localizedMessage ?: "Unknown Error"}. Please check your network connection and configuration.",
                matchingFileIds = emptyList()
            )
        }
    }
}
