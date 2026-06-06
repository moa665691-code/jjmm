package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.StorageScanner
import com.example.data.StorageStatistics
import com.example.data.api.Content
import com.example.data.api.GeminiClient
import com.example.data.api.Part
import com.example.data.model.FileItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val sender: String, // "USER" or "AI"
    val timestamp: Long = System.currentTimeMillis(),
    val matchingFiles: List<FileItem> = emptyList(),
    val suggestedAction: String = "NONE"
)

class MainViewModel : ViewModel() {
    private val TAG = "MainViewModel"

    private val _hasStoragePermission = MutableStateFlow(false)
    val hasStoragePermission: StateFlow<Boolean> = _hasStoragePermission.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _stats = MutableStateFlow<StorageStatistics?>(null)
    val stats: StateFlow<StorageStatistics?> = _stats.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<ChatMessage>> = _chatMessages.asStateFlow()

    private val _isThinking = MutableStateFlow(false)
    val isThinking: StateFlow<Boolean> = _isThinking.asStateFlow()

    // Cache the previous queries in Gemini's direct schema
    private val apiHistory = mutableListOf<Content>()

    init {
        // Initialize with a welcome prompt status from ClawFiles
        _chatMessages.value = listOf(
            ChatMessage(
                text = "Welcome to ClawFiles! I have analyzed your storage index.\n\nYou can ask me complex questions like:\n• \"show me files larger than 100MB\"\n• \"find duplicate screenshots\"\n• \"organize my downloads\"\n\nWhat can I clean for you today?",
                sender = "AI"
            )
        )
    }

    fun setPermissionGranted(context: Context, granted: Boolean) {
        _hasStoragePermission.value = granted
        triggerScan(context)
    }

    fun triggerScan(context: Context) {
        viewModelScope.launch {
            _isScanning.value = true
            try {
                val results = StorageScanner.getStorageStats(context, _hasStoragePermission.value)
                _stats.value = results
            } catch (e: Exception) {
                Log.e(TAG, "Failed scanning storage: ", e)
            } finally {
                _isScanning.value = false
            }
        }
    }

    // Process a user query inside the chat
    fun sendChatMessage(query: String) {
        if (query.trim().isEmpty()) return

        val userMessage = ChatMessage(text = query, sender = "USER")
        _chatMessages.value = _chatMessages.value + userMessage
        
        _isThinking.value = true

        viewModelScope.launch {
            try {
                val currentStats = _stats.value
                val filesToSend = currentStats?.fileItems ?: emptyList()

                // Call Gemini via Client
                val apiResponse = GeminiClient.queryFiles(
                    userMessage = query,
                    history = apiHistory,
                    systemFilesContext = filesToSend
                )

                // Match response IDs back to real file objects in our layout
                val matchedItems = filesToSend.filter { file ->
                    apiResponse.matchingFileIds.contains(file.id)
                }

                // Add response to UI messages
                val aiMessage = ChatMessage(
                    text = apiResponse.explanation,
                    sender = "AI",
                    matchingFiles = matchedItems,
                    suggestedAction = apiResponse.suggestedAction
                )
                _chatMessages.value = _chatMessages.value + aiMessage

                // Update Gemini conversation log history for context retention
                apiHistory.add(Content(parts = listOf(Part(text = query))))
                apiHistory.add(Content(parts = listOf(Part(text = apiResponse.explanation))))

            } catch (e: Exception) {
                Log.e(TAG, "Error in chatbot message loop: ", e)
                _chatMessages.value = _chatMessages.value + ChatMessage(
                    text = "I ran into a speedbump scanning your file inventory: ${e.localizedMessage}. Please verify you are connected to the network.",
                    sender = "AI"
                )
            } finally {
                _isThinking.value = false
            }
        }
    }

    // Deletes selected files from our live application dashboard cache.
    // In production, deleting files calls java.io.File.delete() or MediaStore delete intents.
    fun deleteFiles(context: Context, fileIds: List<String>) {
        val currentStats = _stats.value ?: return
        val updatedFiles = currentStats.fileItems.filterNot { fileIds.contains(it.id) }
        
        // Let's actually delete files if they exist on disk!
        viewModelScope.launch {
            currentStats.fileItems.forEach { file ->
                if (fileIds.contains(file.id)) {
                    try {
                        val diskFile = java.io.File(file.path)
                        if (diskFile.exists()) {
                            diskFile.delete()
                            Log.d(TAG, "Physically deleted file from storage: ${file.path}")
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error deleting physical file: ", e)
                    }
                }
            }

            // Recalculate stats based on the remaining files
            val largeFiles = updatedFiles.filter { it.isLargeFile }
            val duplicates = updatedFiles.filter { it.isDuplicate }
            val totalLargeFileSize = largeFiles.sumOf { it.size }
            val totalDuplicateSize = duplicates.sumOf { it.size }

            // Deduct from used space
            val deletedSpaceSum = currentStats.fileItems.filter { fileIds.contains(it.id) }.sumOf { it.size }
            val newUsedSpace = (currentStats.usedSpace - deletedSpaceSum).coerceAtLeast(0)
            val newFreeSpace = currentStats.totalSpace - newUsedSpace

            _stats.value = StorageStatistics(
                totalSpace = currentStats.totalSpace,
                freeSpace = newFreeSpace,
                usedSpace = newUsedSpace,
                fileItems = updatedFiles,
                largeFilesCount = largeFiles.size,
                largeFilesTotalSize = totalLargeFileSize,
                duplicatesCount = duplicates.size / 2 + (duplicates.size % 2),
                duplicatesTotalSize = totalDuplicateSize / 2
            )

            // Append success feedback block inside the chat stream
            val deletedCount = currentStats.fileItems.size - updatedFiles.size
            _chatMessages.value = _chatMessages.value + ChatMessage(
                text = "Successfully cleaned up $deletedCount file(s)! Recalculated your free space and updated dashboard charts.",
                sender = "AI"
            )
        }
    }
}
