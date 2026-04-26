package com.example.glossago

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.glossago.ui.theme.GlossaGoTheme
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

data class TranslationItem(
    val originalText: String,
    val translatedText: String,
    val targetLanguage: String
)

val languageOptions = mapOf(
    "Nepali" to "ne",
    "Russian" to "ru",
    "Estonian" to "et"
)

suspend fun translateText(text: String, targetLang: String): String {
    return withContext(Dispatchers.IO) {
        try {
            val encoded = URLEncoder.encode(text, "UTF-8")
            val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=en|$targetLang"
            val client = OkHttpClient()
            val request = Request.Builder().url(url).build()
            val response = client.newCall(request).execute()
            val body = response.body?.string() ?: return@withContext "Error: No response"
            val json = JSONObject(body)
            json.getJSONObject("responseData").getString("translatedText")
        } catch (e: Exception) {
            "Error: ${e.message}"
        }
    }
}

fun saveTranslationToFirestore(item: TranslationItem) {
    val db = FirebaseFirestore.getInstance()
    val translation = hashMapOf(
        "originalText" to item.originalText,
        "translatedText" to item.translatedText,
        "targetLanguage" to item.targetLanguage,
        "timestamp" to System.currentTimeMillis()
    )
    db.collection("translations")
        .add(translation)
        .addOnSuccessListener {
            println("Saved to Firestore")
        }
        .addOnFailureListener { e ->
            println("Error: ${e.message}")
        }
}

@Composable
fun GlossaGoApp() {
    val navController = rememberNavController()
    val historyList = remember { mutableStateListOf<TranslationItem>() }

    NavHost(
        navController = navController,
        startDestination = "translate"
    ) {
        composable("translate") {
            TranslateScreen(
                onGoToHistory = { navController.navigate("history") },
                onAddTranslation = { item ->
                    historyList.add(0, item)
                    saveTranslationToFirestore(item)
                }
            )
        }
        composable("history") {
            HistoryScreen(
                historyList = historyList,
                onBack = { navController.popBackStack() }
            )
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GlossaGoTheme {
                GlossaGoApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslateScreen(
    onGoToHistory: () -> Unit,
    onAddTranslation: (TranslationItem) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    var resultText by remember { mutableStateOf("") }
    var selectedLanguage by remember { mutableStateOf("Nepali") }
    var isLoading by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "GlossaGo",
                style = MaterialTheme.typography.headlineMedium
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "English to your language",
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                label = { Text("Enter English text") },
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Translate to:",
                style = MaterialTheme.typography.bodyMedium
            )

            Spacer(modifier = Modifier.height(8.dp))

            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = !expanded }
            ) {
                OutlinedTextField(
                    value = selectedLanguage,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Target Language") },
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor()
                )
                ExposedDropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    languageOptions.keys.forEach { language ->
                        DropdownMenuItem(
                            text = { Text(language) },
                            onClick = {
                                selectedLanguage = language
                                expanded = false
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = {
                    if (inputText.isNotBlank()) {
                        isLoading = true
                        errorMessage = ""
                        val langCode = languageOptions[selectedLanguage] ?: "ne"
                        CoroutineScope(Dispatchers.Main).launch {
                            val result = translateText(inputText, langCode)
                            if (result.startsWith("Error")) {
                                errorMessage = "Translation failed. Check your internet connection."
                                isLoading = false
                            } else {
                                resultText = result
                                onAddTranslation(
                                    TranslationItem(
                                        originalText = inputText,
                                        translatedText = result,
                                        targetLanguage = selectedLanguage
                                    )
                                )
                                isLoading = false
                            }
                        }
                    } else {
                        errorMessage = "Please enter some text to translate"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = !isLoading
            ) {
                Text(if (isLoading) "Translating..." else "Translate")
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onGoToHistory,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("View History")
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (errorMessage.isNotBlank()) {
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (resultText.isNotBlank()) {
                Text(
                    text = "Translation:",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = resultText,
                    style = MaterialTheme.typography.bodyLarge
                )
            }
        }
    }
}

@Composable
fun HistoryScreen(
    historyList: List<TranslationItem>,
    onBack: () -> Unit
) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
        ) {
            Text(
                text = "Translation History",
                style = MaterialTheme.typography.headlineMedium
            )

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Back")
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (historyList.isEmpty()) {
                Text(
                    text = "No translations yet",
                    style = MaterialTheme.typography.bodyLarge
                )
            } else {
                historyList.forEach { item ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Original: ${item.originalText}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = "→ ${item.translatedText}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Language: ${item.targetLanguage}",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}