package com.bilisimiz.sametdundardestanteknoloji

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import java.io.File
import androidx.activity.ComponentActivity
import com.google.firebase.messaging.FirebaseMessaging
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.bilisimiz.sametdundardestanteknoloji.ui.theme.SametDundarDestanTeknolojiTheme

class MainActivity : ComponentActivity() {

    private val PREFS_NAME = "DestanTeknolojiPrefs"
    private val UPLOADED_FILES_KEY = "uploaded_files"

    // İzin istekleri için launcher
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val grantedPermissions = mutableListOf<String>()
        val deniedPermissions = mutableListOf<String>()

        permissions.entries.forEach { entry ->
            if (entry.value) {
                grantedPermissions.add(entry.key)
            } else {
                deniedPermissions.add(entry.key)
            }
        }

        if (grantedPermissions.isNotEmpty()) {
            Log.d("MainActivity", "Verilen izinler: ${grantedPermissions.joinToString(", ")}")
        }

        if (deniedPermissions.isNotEmpty()) {
            Log.w("MainActivity", "Reddedilen izinler: ${deniedPermissions.joinToString(", ")}")

            // Kullanıcıya hangi izinlerin reddedildiğini göster
            val deniedPermissionNames = deniedPermissions.map { permission ->
                when (permission) {
                    Manifest.permission.POST_NOTIFICATIONS -> "Bildirimler"
                    Manifest.permission.READ_MEDIA_IMAGES -> "Resimler"
                    Manifest.permission.READ_MEDIA_VIDEO -> "Videolar"
                    Manifest.permission.READ_MEDIA_AUDIO -> "Ses dosyaları"
                    Manifest.permission.READ_EXTERNAL_STORAGE -> "Dosya erişimi"
                    else -> permission
                }
            }

            Toast.makeText(
                this,
                "Reddedilen izinler: ${deniedPermissionNames.joinToString(", ")}",
                Toast.LENGTH_LONG
            ).show()
        }

        if (deniedPermissions.isEmpty()) {
            Toast.makeText(this, "Tüm gerekli izinler verildi", Toast.LENGTH_SHORT).show()
            // İzinler verildikten sonra bildirim sistemini kur
            setupNotificationSystem()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Gerekli izinleri kontrol et
        checkAndRequestPermissions()

        setContent {
            SametDundarDestanTeknolojiTheme {
                MainScreen()
            }
        }
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf<String>()

        // Android 13+ (API 33+) için bildirim izni
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        // Android 13+ için READ_MEDIA_* izinleri, eski sürümler için READ_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ için medya izinleri
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_MEDIA_IMAGES)
            }

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_MEDIA_VIDEO)
            }

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_MEDIA_AUDIO)
            }
        } else {
            // Android 12 ve altı için eski storage izni
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                permissions.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        }

        if (permissions.isNotEmpty()) {
            Log.d("MainActivity", "İstenen izinler: ${permissions.joinToString(", ")}")
            requestPermissionLauncher.launch(permissions.toTypedArray())
        } else {
            Log.d("MainActivity", "Tüm gerekli izinler zaten verilmiş")
            // İzinler zaten verilmişse bildirim sistemini kur
            setupNotificationSystem()
        }
    }

    private fun setupNotificationSystem() {
        // Firebase Cloud Messaging'i başlat
        setupFirebaseMessaging()
    }

    /**
     * Firebase Cloud Messaging'i başlatır
     */
    private fun setupFirebaseMessaging() {
        try {
            // FCM token'ı al
            FirebaseMessaging.getInstance().token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    Log.d("MainActivity", "FCM Token: $token")

                    // Token'ı SharedPreferences'a kaydet
                    saveFCMToken(token)

                } else {
                    Log.e("MainActivity", "FCM token alınamadı: ${task.exception?.message}")
                }
            }

            // Topic'e abone ol (isteğe bağlı)
            FirebaseMessaging.getInstance().subscribeToTopic("destan_teknoloji")
                .addOnCompleteListener { task ->
                    if (task.isSuccessful) {
                        Log.d("MainActivity", "FCM topic'e abone olundu: destan_teknoloji")
                    } else {
                        Log.e(
                            "MainActivity",
                            "FCM topic aboneliği başarısız: ${task.exception?.message}"
                        )
                    }
                }

        } catch (e: Exception) {
            Log.e("MainActivity", "Firebase Messaging kurulum hatası: ${e.message}")
        }
    }

    /**
     * FCM token'ı SharedPreferences'a kaydeder
     */
    private fun saveFCMToken(token: String) {
        try {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().putString("fcm_token", token).apply()
            Log.d("MainActivity", "FCM token kaydedildi")
        } catch (e: Exception) {
            Log.e("MainActivity", "FCM token kaydetme hatası: ${e.message}")
        }
    }

    /**
     * SharedPreferences'tan yüklenen dosyaları yükler
     */
    fun getUploadedFiles(): List<Uri> {
        return try {
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val fileStrings = prefs.getStringSet(UPLOADED_FILES_KEY, emptySet()) ?: emptySet()

            val files = fileStrings.mapNotNull { fileString ->
                try {
                    val uri = Uri.parse(fileString)
                    // Dosyanın hala mevcut olup olmadığını kontrol et
                    if (isFileExists(uri)) {
                        uri
                    } else {
                        null
                    }
                } catch (e: Exception) {
                    Log.w("MainActivity", "URI parse hatası: $fileString")
                    null
                }
            }

            Log.d("MainActivity", "Yüklenen dosyalar yüklendi: ${files.size} dosya")
            files
        } catch (e: Exception) {
            Log.e("MainActivity", "Dosya yükleme hatası: ${e.message}")
            emptyList()
        }
    }

    /**
     * Dosyanın hala mevcut olup olmadığını kontrol eder
     */
    private fun isFileExists(uri: Uri): Boolean {
        return try {
            when (uri.scheme) {
                "file" -> {
                    val file = File(uri.path ?: "")
                    file.exists()
                }

                "content" -> {
                    contentResolver.openInputStream(uri)?.use { true } ?: false
                }

                else -> false
            }
        } catch (e: Exception) {
            Log.w("MainActivity", "Dosya kontrol hatası: ${e.message}")
            false
        }
    }

    /**
     * Yüklenen dosyaları temizler
     */
    fun clearUploadedFiles() {
        try {
            // Önce mevcut dosyaları al
            val existingFiles = getUploadedFiles()

            // SharedPreferences'tan temizle
            val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit().remove(UPLOADED_FILES_KEY).apply()

            // External storage'dan dosyaları sil
            existingFiles.forEach { uri ->
                try {
                    when (uri.scheme) {
                        "file" -> {
                            val file = File(uri.path ?: "")
                            if (file.exists()) {
                                val deleted = file.delete()
                                if (deleted) {
                                    Log.d("MainActivity", "Dosya silindi: ${file.absolutePath}")
                                } else {
                                    Log.w("MainActivity", "Dosya silinemedi: ${file.absolutePath}")
                                }
                            }
                        }

                        "content" -> {
                            // Content URI'ları için content resolver kullan
                            val deleted = contentResolver.delete(uri, null, null)
                            if (deleted > 0) {
                                Log.d("MainActivity", "Content URI dosyası silindi: $uri")
                            } else {
                                Log.w("MainActivity", "Content URI dosyası silinemedi: $uri")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("MainActivity", "Dosya silme hatası ($uri): ${e.message}")
                }
            }

            Log.d(
                "MainActivity",
                "Yüklenen dosyalar tamamen temizlendi: ${existingFiles.size} dosya"
            )
        } catch (e: Exception) {
            Log.e("MainActivity", "Dosya temizleme hatası: ${e.message}")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableStateOf(0) }
    var selectedFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var uploadedFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }

    // Yüklenen dosyaları LocalContext'ten al
    val context = LocalContext.current
    val mainActivity = context as? MainActivity

    // Uygulama açıldığında yüklenen dosyaları yükle
    LaunchedEffect(Unit) {
        mainActivity?.let { activity ->
            uploadedFiles = activity.getUploadedFiles()
        }
    }

    val tabs = listOf("Ana Sayfa", "Web Sayfası")

    Scaffold(
        bottomBar = {
            NavigationBar {
                tabs.forEachIndexed { index, title ->
                    NavigationBarItem(
                        icon = {
                            when (index) {
                                0 -> Icon(Icons.Default.Home, contentDescription = null)
                                1 -> Icon(Icons.Default.Web, contentDescription = null)
                            }
                        },
                        label = { Text(title) },
                        selected = selectedTab == index,
                        onClick = { selectedTab = index }
                    )
                }
            }
        },
        modifier = modifier
    ) { innerPadding ->
        when (selectedTab) {
            0 -> HomeTab(
                uploadedFiles = uploadedFiles,
                onFilesCleared = {
                    uploadedFiles = emptyList()
                },
                modifier = Modifier.padding(innerPadding)
            )

            1 -> WebViewTab(
                onFilesSelected = { files ->
                    selectedFiles = files
                },
                onFilesUploaded = { files ->
                    // Yeni dosyaları mevcut listeye ekle
                    uploadedFiles = uploadedFiles + files
                    // Ana sayfaya dön
                    selectedTab = 0
                },
                modifier = Modifier.padding(innerPadding)
            )
        }
    }
}

@Composable
fun HomeTab(
    uploadedFiles: List<Uri> = emptyList(),
    onFilesCleared: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Dosya açma fonksiyonu
    fun openFile(context: Context, uri: Uri) {
        try {
            // URI'yi logla
            Log.d("HomeTab", "Opening file: $uri")

            // File URI'ları için FileProvider kullan
            val safeUri = if (uri.scheme == "file") {
                try {
                    val file = File(uri.path ?: "")
                    if (file.exists()) {
                        FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                    } else {
                        Log.e("HomeTab", "File does not exist: ${file.absolutePath}")
                        return
                    }
                } catch (e: Exception) {
                    Log.e("HomeTab", "Error creating FileProvider URI: ${e.message}")
                    uri // Fallback olarak orijinal URI'yi kullan
                }
            } else {
                uri // Content URI'ları için değişiklik yapma
            }

            Log.d("HomeTab", "Safe URI: $safeUri")

            // MIME type'ı al
            val mimeType = getMimeType(context, safeUri)
            Log.d("HomeTab", "MIME type: $mimeType")

            // PDF dosyaları için özel işlem
            if (mimeType == "application/pdf" || safeUri.toString().lowercase().contains(".pdf")) {
                Log.d("HomeTab", "PDF file detected, trying to open with PDF viewer")

                // PDF için özel intent
                val pdfIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(safeUri, "application/pdf")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }

                if (pdfIntent.resolveActivity(context.packageManager) != null) {
                    Log.d("HomeTab", "Starting PDF viewer activity")
                    context.startActivity(pdfIntent)
                    return
                } else {
                    Log.d("HomeTab", "No PDF viewer found, trying generic viewer")
                }
            }

            // Genel dosya açma işlemi
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(safeUri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            // Intent'i kontrol et
            if (intent.resolveActivity(context.packageManager) != null) {
                Log.d("HomeTab", "Starting activity for intent: $intent")
                context.startActivity(intent)
            } else {
                // MIME type olmadan dene
                val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                    setData(safeUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }

                if (fallbackIntent.resolveActivity(context.packageManager) != null) {
                    Log.d("HomeTab", "Starting fallback activity for intent: $fallbackIntent")
                    context.startActivity(fallbackIntent)
                } else {
                    // Son çare: dosyayı paylaş
                    Log.w("HomeTab", "No activity found for URI: $safeUri, trying to share")
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, safeUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }

                    if (shareIntent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(
                            Intent.createChooser(
                                shareIntent,
                                "Dosyayı açmak için uygulama seçin"
                            )
                        )
                    } else {
                        Log.w("HomeTab", "No activity found for URI: $safeUri")
                        Toast.makeText(
                            context,
                            "Bu dosya türü için uygun uygulama bulunamadı",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("HomeTab", "Error opening file: ${e.message}", e)
            try {
                context?.let { ctx ->
                    Toast.makeText(ctx, "Dosya açılamadı: ${e.message}", Toast.LENGTH_SHORT).show()
                } ?: run {
                    Log.e("HomeTab", "Context is null, cannot show Toast")
                }
            } catch (toastError: Exception) {
                Log.e("HomeTab", "Error showing Toast: ${toastError.message}")
            }
        }
    }

    // MIME type belirleme fonksiyonu
    fun getMimeType(context: Context, uri: Uri): String {

        return try {
            // Önce ContentResolver'dan MIME type'ı al
            context.contentResolver.getType(uri)?.let {
                Log.d("HomeTab", "MIME type from ContentResolver: $it")
                return it
            }

            // Fallback: URI'den dosya uzantısına göre belirle
            val uriString = uri.toString().lowercase()
            val extension = when {
                uriString.contains(".jpg") || uriString.contains(".jpeg") -> "image/jpeg"
                uriString.contains(".png") -> "image/png"
                uriString.contains(".gif") -> "image/gif"
                uriString.contains(".bmp") -> "image/bmp"
                uriString.contains(".webp") -> "image/webp"
                uriString.contains(".pdf") -> "application/pdf"
                uriString.contains(".doc") -> "application/msword"
                uriString.contains(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                uriString.contains(".xls") -> "application/vnd.ms-excel"
                uriString.contains(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                uriString.contains(".ppt") -> "application/vnd.ms-powerpoint"
                uriString.contains(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                uriString.contains(".txt") -> "text/plain"
                uriString.contains(".rtf") -> "application/rtf"
                uriString.contains(".mp4") -> "video/mp4"
                uriString.contains(".avi") -> "video/x-msvideo"
                uriString.contains(".mov") -> "video/quicktime"
                uriString.contains(".mp3") -> "audio/mpeg"
                uriString.contains(".wav") -> "audio/wav"
                uriString.contains(".zip") -> "application/zip"
                uriString.contains(".rar") -> "application/x-rar-compressed"
                uriString.contains(".7z") -> "application/x-7z-compressed"
                else -> "*/*"
            }
            Log.d("HomeTab", "MIME type from extension: $extension")
            extension
        } catch (e: Exception) {
            Log.e("HomeTab", "Error getting MIME type: ${e.message}")
            "*/*"
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Başlık bölümü
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(32.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Home,
                contentDescription = null,
                modifier = Modifier.size(100.dp),
                tint = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Destan Teknoloji",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Hoş geldiniz! Aşağıdaki sekmelerden istediğiniz işlemi yapabilirsiniz.",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 32.dp),
                textAlign = TextAlign.Center
            )
        }

        // Yüklenen dosyalar bölümü
        if (uploadedFiles.isNotEmpty()) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📁 Yüklenen Dosyalar (${uploadedFiles.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )

                        TextButton(
                            onClick = {
                                // Dosyaları temizle

                                val mainActivity = context as? MainActivity
                                mainActivity?.clearUploadedFiles()
                                // Callback ile MainScreen'e bildir
                                onFilesCleared()

                            }
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = null)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Temizle")
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uploadedFiles) { uri ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        openFile(context, uri)

                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                ),
                                elevation = CardDefaults.cardElevation(
                                    defaultElevation = 2.dp,
                                    pressedElevation = 4.dp
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = when {
                                            uri.toString().contains(".jpg") || uri.toString()
                                                .contains(".jpeg") -> Icons.Default.Image

                                            uri.toString().contains(".png") -> Icons.Default.Image
                                            uri.toString().contains(".gif") -> Icons.Default.Image
                                            uri.toString()
                                                .contains(".pdf") -> Icons.Default.PictureAsPdf

                                            uri.toString().contains(".doc") || uri.toString()
                                                .contains(".docx") -> Icons.Default.Description

                                            else -> Icons.Default.InsertDriveFile
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = uri.lastPathSegment ?: "Bilinmeyen dosya",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "Dosyayı açmak için tıklayın",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontStyle = FontStyle.Italic
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Default.OpenInNew,
                                        contentDescription = "Dosyayı Aç",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Yüklenen dosya yoksa bilgi kartı göster
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = "Henüz dosya yüklenmedi",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = "Dosya yüklemek için 'Web Sayfası' sekmesini kullanın",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * URI'den MIME type'ı alır
 */
private fun getMimeType(context: Context, uri: Uri): String {
    return try {
        // Önce ContentResolver'dan MIME type'ı al
        context.contentResolver.getType(uri)?.let {
            Log.d("MainActivity", "MIME type from ContentResolver: $it")
            return it
        }

        // Fallback: URI'den dosya uzantısına göre belirle
        val uriString = uri.toString().lowercase()
        val extension = when {
            uriString.contains(".jpg") || uriString.contains(".jpeg") -> "image/jpeg"
            uriString.contains(".png") -> "image/png"
            uriString.contains(".gif") -> "image/gif"
            uriString.contains(".bmp") -> "image/bmp"
            uriString.contains(".webp") -> "image/webp"
            uriString.contains(".pdf") -> "application/pdf"
            uriString.contains(".doc") -> "application/msword"
            uriString.contains(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            uriString.contains(".xls") -> "application/vnd.ms-excel"
            uriString.contains(".xlsx") -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            uriString.contains(".ppt") -> "application/vnd.ms-powerpoint"
            uriString.contains(".pptx") -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            uriString.contains(".txt") -> "text/plain"
            uriString.contains(".rtf") -> "application/rtf"
            uriString.contains(".mp4") -> "video/mp4"
            uriString.contains(".avi") -> "video/x-msvideo"
            uriString.contains(".mov") -> "video/quicktime"
            uriString.contains(".mp3") -> "audio/mpeg"
            uriString.contains(".wav") -> "audio/wav"
            uriString.contains(".zip") -> "application/zip"
            uriString.contains(".rar") -> "application/x-rar-compressed"
            uriString.contains(".7z") -> "application/x-7z-compressed"
            else -> "*/*"
        }
        Log.d("MainActivity", "MIME type from extension: $extension")
        extension
    } catch (e: Exception) {
        Log.e("MainActivity", "Error getting MIME type: ${e.message}")
        "*/*"
    }
}

@Composable
fun WebViewTab(
    onFilesSelected: (List<Uri>) -> Unit,
    onFilesUploaded: (List<Uri>) -> Unit,
    modifier: Modifier = Modifier
) {
    WebViewComponent(
        onFilesSelected = onFilesSelected,
        onFilesUploaded = onFilesUploaded,
        modifier = modifier
    )
}
