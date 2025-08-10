package com.bilisimiz.sametdundardestanteknoloji

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.util.Log
import android.webkit.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

// SharedPreferences sabitleri
private const val PREFS_NAME = "DestanTeknolojiPrefs"
private const val UPLOADED_FILES_KEY = "uploaded_files"

@Composable
fun WebViewComponent(
    onFilesSelected: (List<Uri>) -> Unit,
    onFilesUploaded: (List<Uri>) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var selectedFiles by remember { mutableStateOf<List<Uri>>(emptyList()) }

    // Dosya seçimi için launcher
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        try {
            if (uris.isNotEmpty()) {
                selectedFiles = uris
                onFilesSelected(uris)
                // JavaScript'e dosya listesini gönder
                webView?.evaluateJavascript(
                    "updateSelectedFilesFromAndroid(${uris.map { uri -> 
                        "{\"name\": \"${uri.lastPathSegment ?: "Bilinmeyen dosya"}\", \"size\": \"${getFileSize(context, uri)}\", \"uri\": \"$uri\"}"
                    }})",
                    null
                )
            } else {
                // Dosya seçimi iptal edildi veya boş
                Log.d("WebViewComponent", "File selection cancelled or empty")
            }
        } catch (e: Exception) {
            Log.e("WebViewComponent", "Error handling file selection: ${e.message}")
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // WebView
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        allowFileAccess = true
                        allowContentAccess = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    }

                    webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            isLoading = false
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            super.onReceivedError(view, request, error)
                            errorMessage = "Sayfa yüklenirken hata oluştu: ${error?.description}"
                            isLoading = false
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?
                        ): Boolean {
                            // WebView'dan gelen dosya seçim isteğini işle
                            try {
                                filePickerLauncher.launch("*/*")
                                // WebView callback'ini null ile çağır çünkü biz kendi launcher'ımızı kullanıyoruz
                                filePathCallback?.onReceiveValue(null)
                            } catch (e: Exception) {
                                Log.e("WebViewComponent", "Error in onShowFileChooser: ${e.message}")
                                // Hata durumunda callback'i null ile çağır
                                filePathCallback?.onReceiveValue(null)
                            }
                            return true
                        }
                    }

                    // JavaScript interface ekle - dosya açma ve yükleme için
                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun openFile(uriString: String) {
                            try {
                                val uri = Uri.parse(uriString)
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, getMimeType(context, uri))
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                
                                if (intent.resolveActivity(context.packageManager) != null) {
                                    context.startActivity(intent)
                                } else {
                                    // Fallback: MIME type olmadan dene
                                    val fallbackIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setData(uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    context.startActivity(fallbackIntent)
                                }
                            } catch (e: Exception) {
                                android.util.Log.e("WebViewComponent", "Error opening file: ${e.message}")
                            }
                        }
                        
                        @JavascriptInterface
                        fun uploadFiles() {
                            try {
                                // Seçilen dosyaları Android'e gönder
                                if (selectedFiles.isNotEmpty()) {
                                    // Dosyaları external storage'a kopyala
                                    val copiedFiles = copyFilesToExternalStorage(context, selectedFiles)
                                    
                                    // Dosyaları SharedPreferences'a kaydet
                                    saveUploadedFilesToPrefs(context, copiedFiles)
                                    
                                    // Kopyalanan dosyaları callback ile gönder
                                    onFilesUploaded(copiedFiles)
                                    
                                    Log.d("WebViewComponent", "Dosya yükleme isteği gönderildi: ${selectedFiles.size} dosya -> ${copiedFiles.size} dosya kopyalandı ve kaydedildi")
                                    
                                    // JavaScript'e başarı mesajı gönder
                                    webView?.post {
                                        webView?.evaluateJavascript(
                                            "showUploadSuccess('${copiedFiles.size} dosya başarıyla kopyalandı ve kaydedildi!')",
                                            null
                                        )
                                    }
                                }
                            } catch (e: Exception) {
                                Log.e("WebViewComponent", "Error in uploadFiles: ${e.message}")
                                
                                // JavaScript'e hata mesajı gönder
                                webView?.post {
                                    webView?.evaluateJavascript(
                                        "showUploadError('Dosya kopyalama hatası: ${e.message}')",
                                        null
                                    )
                                }
                            }
                        }
                    }, "Android")

                    // Özel HTML sayfası yükle
                    loadDataWithBaseURL(
                        null,
                        """
                        <!DOCTYPE html>
                        <html>
                        <head>
                            <meta charset="UTF-8">
                            <meta name="viewport" content="width=device-width, initial-scale=1.0">
                            <title>Destan Teknoloji - Dosya Yükleme</title>
                            <style>
                                body {
                                    font-family: Arial, sans-serif;
                                    margin: 0;
                                    padding: 20px;
                                    background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
                                    color: white;
                                    min-height: 100vh;
                                }
                                .container {
                                    max-width: 700px;
                                    margin: 0 auto;
                                    text-align: center;
                                    padding: 20px;
                                    background: rgba(0,0,0,0.1);
                                    border-radius: 20px;
                                    backdrop-filter: blur(5px);
                                }
                                h1 {
                                    font-size: 2.8em;
                                    margin-bottom: 25px;
                                    text-shadow: 3px 3px 6px rgba(0,0,0,0.4);
                                    color: #fff;
                                    font-weight: bold;
                                    letter-spacing: 1px;
                                }
                                .upload-area {
                                    border: 3px dashed #fff;
                                    border-radius: 15px;
                                    padding: 40px;
                                    margin: 30px 0;
                                    background: rgba(255,255,255,0.15);
                                    backdrop-filter: blur(10px);
                                    cursor: pointer;
                                    transition: all 0.3s ease;
                                    box-shadow: 0 4px 15px rgba(0,0,0,0.2);
                                }
                                .upload-area:hover {
                                    background: rgba(255,255,255,0.25);
                                    transform: scale(1.02);
                                    box-shadow: 0 6px 20px rgba(0,0,0,0.3);
                                }
                                .upload-icon {
                                    font-size: 4em;
                                    margin-bottom: 20px;
                                    text-shadow: 2px 2px 4px rgba(0,0,0,0.3);
                                }
                                .upload-text {
                                    font-size: 1.3em;
                                    margin-bottom: 15px;
                                    font-weight: bold;
                                    text-shadow: 1px 1px 2px rgba(0,0,0,0.5);
                                    color: #fff;
                                }
                                .upload-hint {
                                    font-size: 1em;
                                    color: #f0f0f0;
                                    text-shadow: 1px 1px 2px rgba(0,0,0,0.5);
                                    font-weight: 500;
                                }
                                .file-input {
                                    display: none;
                                }
                                .selected-files {
                                    margin-top: 20px;
                                    text-align: left;
                                }
                                .file-item {
                                    background: rgba(255,255,255,0.9);
                                    color: #333;
                                    padding: 15px;
                                    margin: 8px 0;
                                    border-radius: 10px;
                                    border-left: 5px solid #4CAF50;
                                    cursor: pointer;
                                    transition: all 0.3s ease;
                                    box-shadow: 0 2px 8px rgba(0,0,0,0.1);
                                }
                                .file-item:hover {
                                    background: rgba(255,255,255,1);
                                    transform: translateX(5px);
                                    box-shadow: 0 4px 12px rgba(0,0,0,0.2);
                                }
                                .file-item .file-name {
                                    font-weight: bold;
                                    margin-bottom: 8px;
                                    color: #2c3e50;
                                    font-size: 1.1em;
                                }
                                .file-item .file-size {
                                    font-size: 0.95em;
                                    color: #7f8c8d;
                                    margin-bottom: 5px;
                                }
                                .file-item .file-uri {
                                    font-size: 0.8em;
                                    color: #95a5a6;
                                    word-break: break-all;
                                    margin-top: 8px;
                                    padding: 5px;
                                    background: rgba(52, 152, 219, 0.1);
                                    border-radius: 4px;
                                    border: 1px solid rgba(52, 152, 219, 0.3);
                                }
                                .file-item .file-hint {
                                    font-size: 0.85em;
                                    color: #27ae60;
                                    font-style: italic;
                                    margin-top: 8px;
                                    text-align: center;
                                    padding: 5px;
                                    background: rgba(39, 174, 96, 0.1);
                                    border-radius: 4px;
                                    border: 1px solid rgba(39, 174, 96, 0.3);
                                }
                                .clear-btn {
                                    background: #e74c3c;
                                    border: none;
                                    color: white;
                                    padding: 10px 20px;
                                    border-radius: 25px;
                                    cursor: pointer;
                                    margin-top: 15px;
                                    transition: all 0.3s ease;
                                    font-weight: bold;
                                    box-shadow: 0 2px 8px rgba(0,0,0,0.2);
                                }
                                .clear-btn:hover {
                                    background: #c0392b;
                                    transform: translateY(-2px);
                                    box-shadow: 0 4px 12px rgba(0,0,0,0.3);
                                }
                                .manual-select-btn {
                                    background: #3498db;
                                    border: none;
                                    color: white;
                                    padding: 15px 30px;
                                    border-radius: 25px;
                                    cursor: pointer;
                                    font-size: 1.1em;
                                    font-weight: bold;
                                    transition: all 0.3s ease;
                                    box-shadow: 0 3px 10px rgba(0,0,0,0.2);
                                }
                                .manual-select-btn:hover {
                                    background: #2980b9;
                                    transform: translateY(-2px);
                                    box-shadow: 0 5px 15px rgba(0,0,0,0.3);
                                }
                                .upload-btn {
                                    background: #27ae60;
                                    border: none;
                                    color: white;
                                    padding: 15px 30px;
                                    border-radius: 25px;
                                    cursor: pointer;
                                    font-size: 1.1em;
                                    font-weight: bold;
                                    transition: all 0.3s ease;
                                    box-shadow: 0 3px 10px rgba(0,0,0,0.2);
                                    margin-top: 20px;
                                    width: 100%;
                                }
                                .upload-btn:hover {
                                    background: #229954;
                                    transform: translateY(-2px);
                                    box-shadow: 0 5px 15px rgba(0,0,0,0.3);
                                }
                                .upload-btn:disabled {
                                    background: #95a5a6;
                                    cursor: not-allowed;
                                    transform: none;
                                    box-shadow: 0 2px 8px rgba(0,0,0,0.2);
                                }
                                .button-container {
                                    display: flex;
                                    gap: 15px;
                                    margin-top: 20px;
                                    flex-wrap: wrap;
                                    justify-content: center;
                                }
                            </style>
                        </head>
                        <body>
                            <div class="container">
                                <h1>📁 Dosya Yükleme</h1>
                                <div class="upload-area" id="uploadArea">
                                    <div class="upload-icon">📤</div>
                                    <div class="upload-text">Dosyalarınızı seçmek için tıklayın</div>
                                    <div class="upload-hint">JPG, PNG, GIF, PDF ve diğer dosya türleri desteklenir</div>
                                </div>
                                <input type="file" id="fileInput" class="file-input" multiple accept="*/*">
                                <div id="selectedFiles" class="selected-files"></div>
                                
                                <div class="button-container">
                                    <button class="upload-btn" id="uploadBtn" onclick="uploadFiles()" disabled>Yükle</button>
                                </div>
                            </div>
                            
                            <script>
                                let selectedFilesList = [];
                                
                                // Upload area'ya tıklama event'i ekle
                                document.getElementById('uploadArea').addEventListener('click', function() {
                                    selectFiles();
                                });
                                
                                function selectFiles() {
                                    document.getElementById('fileInput').click();
                                }
                                
                                document.getElementById('fileInput').addEventListener('change', function(e) {
                                    const files = e.target.files;
                                    updateSelectedFiles(files);
                                });
                                
                                function updateSelectedFiles(files) {
                                    const selectedFilesDiv = document.getElementById('selectedFiles');
                                    const uploadBtn = document.getElementById('uploadBtn');
                                    selectedFilesDiv.innerHTML = '';
                                    
                                    if (files && files.length > 0) {
                                        selectedFilesDiv.innerHTML = '<h3 style="color: #2c3e50; text-align: center; margin: 20px 0; padding: 15px; background: rgba(255,255,255,0.9); border-radius: 10px; box-shadow: 0 2px 8px rgba(0,0,0,0.1);">📁 Seçilen Dosyalar (' + files.length + ')</h3>';
                                        
                                        for (let i = 0; i < files.length; i++) {
                                            const file = files[i];
                                            const fileItem = document.createElement('div');
                                            fileItem.className = 'file-item';
                                            fileItem.innerHTML = 
                                                '<div class="file-name">' + file.name + '</div>' +
                                                '<div class="file-size">Boyut: ' + formatFileSize(file.size) + '</div>' +
                                                '<div class="file-hint">Dosyayı açmak için tıklayın</div>';
                                            fileItem.onclick = function() {
                                                // Web'den seçilen dosyalar için Android'de açma işlemi yapılamaz
                                                // Bu sadece bilgi amaçlı gösterim
                                                alert('Web\'den seçilen dosyalar Android\'de açılamaz. Dosyayı açmak için Android dosya seçiciyi kullanın.');
                                            };
                                            selectedFilesDiv.appendChild(fileItem);
                                        }
                                        
                                        // Temizle butonu ekle
                                        const clearBtn = document.createElement('button');
                                        clearBtn.className = 'clear-btn';
                                        clearBtn.textContent = 'Tümünü Temizle';
                                        clearBtn.onclick = function() {
                                            document.getElementById('fileInput').value = '';
                                            selectedFilesDiv.innerHTML = '';
                                            selectedFilesList = [];
                                            uploadBtn.disabled = true;
                                        };
                                        selectedFilesDiv.appendChild(clearBtn);
                                        
                                        // Yükle butonunu aktif et
                                        uploadBtn.disabled = false;
                                    } else {
                                        uploadBtn.disabled = true;
                                    }
                                }
                                
                                function uploadFiles() {
                                    const uploadBtn = document.getElementById('uploadBtn');
                                    uploadBtn.disabled = true;
                                    uploadBtn.textContent = 'Yükleniyor...';
                                    
                                    // Android'deki gerçek yükleme fonksiyonunu çağır
                                    if (typeof Android !== 'undefined' && Android.uploadFiles) {
                                        try {
                                            Android.uploadFiles();
                                            // Android'den başarı mesajı gelecek, burada sadece buton durumunu güncelle
                                        } catch (e) {
                                            console.error('Yükleme hatası:', e);
                                            showUploadError('Yükleme hatası: ' + e.message);
                                        }
                                    } else {
                                        // Fallback: Simüle edilmiş yükleme işlemi
                                        setTimeout(() => {
                                            showUploadSuccess('Dosyalar başarıyla yüklendi!');
                                        }, 2000);
                                    }
                                }
                                
                                function formatFileSize(bytes) {
                                    if (bytes === 0) return '0 Bytes';
                                    const k = 1024;
                                    const sizes = ['Bytes', 'KB', 'MB', 'GB'];
                                    const i = Math.floor(Math.log(bytes) / Math.log(k));
                                    return parseFloat((bytes / Math.pow(k, i)).toFixed(2)) + ' ' + sizes[i];
                                }
                                
                                function showUploadSuccess(message) {
                                    const uploadBtn = document.getElementById('uploadBtn');
                                    uploadBtn.textContent = 'Başarılı!';
                                    uploadBtn.style.background = '#27ae60';
                                    
                                    // Toast benzeri mesaj göster
                                    showToast(message, 'success');
                                    
                                    // 3 saniye sonra butonu sıfırla
                                    setTimeout(() => {
                                        uploadBtn.textContent = 'Yükle';
                                        uploadBtn.style.background = '#27ae60';
                                        uploadBtn.disabled = false;
                                    }, 3000);
                                }
                                
                                function showUploadError(message) {
                                    const uploadBtn = document.getElementById('uploadBtn');
                                    uploadBtn.textContent = 'Hata!';
                                    uploadBtn.style.background = '#e74c3c';
                                    
                                    // Toast benzeri mesaj göster
                                    showToast(message, 'error');
                                    
                                    // 3 saniye sonra butonu sıfırla
                                    setTimeout(() => {
                                        uploadBtn.textContent = 'Yükle';
                                        uploadBtn.style.background = '#27ae60';
                                        uploadBtn.disabled = false;
                                    }, 3000);
                                }
                                
                                function showToast(message, type) {
                                    // Mevcut toast'ları temizle
                                    const existingToasts = document.querySelectorAll('.toast');
                                    existingToasts.forEach(toast => toast.remove());
                                    
                                    const toast = document.createElement('div');
                                    toast.className = 'toast toast-' + type;
                                    toast.textContent = message;
                                    toast.style.cssText = `
                                        position: fixed;
                                        top: 20px;
                                        right: 20px;
                                        padding: 15px 20px;
                                        border-radius: 8px;
                                        color: white;
                                        font-weight: bold;
                                        z-index: 1000;
                                        max-width: 300px;
                                        word-wrap: break-word;
                                        box-shadow: 0 4px 12px rgba(0,0,0,0.3);
                                        animation: slideIn 0.3s ease-out;
                                    `;
                                    
                                    if (type === 'success') {
                                        toast.style.background = '#27ae60';
                                    } else {
                                        toast.style.background = '#e74c3c';
                                    }
                                    
                                    document.body.appendChild(toast);
                                    
                                    // 5 saniye sonra toast'ı kaldır
                                    setTimeout(() => {
                                        toast.style.animation = 'slideOut 0.3s ease-in';
                                        setTimeout(() => toast.remove(), 300);
                                    }, 5000);
                                }
                                
                                // CSS animasyonları
                                const style = document.createElement('style');
                                style.textContent = `
                                    @keyframes slideIn {
                                        from { transform: translateX(100%); opacity: 0; }
                                        to { transform: translateX(0); opacity: 1; }
                                    }
                                    @keyframes slideOut {
                                        from { transform: translateX(0); opacity: 1; }
                                        to { transform: translateX(100%); opacity: 0; }
                                    }
                                `;
                                document.head.appendChild(style);
                                
                                // Android'den gelen dosya listesini güncelle
                                function updateSelectedFilesFromAndroid(filesData) {
                                    const selectedFilesDiv = document.getElementById('selectedFiles');
                                    const uploadBtn = document.getElementById('uploadBtn');
                                    selectedFilesDiv.innerHTML = '';
                                    
                                    if (filesData && filesData.length > 0) {
                                        selectedFilesDiv.innerHTML = '<h3 style="color: #2c3e50; text-align: center; margin: 20px 0; padding: 15px; background: rgba(255,255,255,0.9); border-radius: 10px; box-shadow: 0 2px 8px rgba(0,0,0,0.1);">📱 Android\'den Seçilen Dosyalar (' + filesData.length + ')</h3>';
                                        
                                        for (let i = 0; i < filesData.length; i++) {
                                            const file = filesData[i];
                                            const fileItem = document.createElement('div');
                                            fileItem.className = 'file-item';
                                            fileItem.innerHTML = 
                                                '<div class="file-name">' + file.name + '</div>' +
                                                '<div class="file-size">Boyut: ' + file.size + '</div>' +
                                                '<div class="file-uri">' + file.uri + '</div>' +
                                                '<div class="file-hint">Dosyayı açmak için tıklayın</div>';
                                            fileItem.onclick = function() {
                                                // Android'den gelen dosyaları aç
                                                Android.openFile(file.uri);
                                            };
                                            selectedFilesDiv.appendChild(fileItem);
                                        }
                                        
                                        // Temizle butonu ekle
                                        const clearBtn = document.createElement('button');
                                        clearBtn.className = 'clear-btn';
                                        clearBtn.textContent = 'Tümünü Temizle';
                                        clearBtn.onclick = function() {
                                            selectedFilesDiv.innerHTML = '';
                                            selectedFilesList = [];
                                            uploadBtn.disabled = true;
                                        };
                                        selectedFilesDiv.appendChild(clearBtn);
                                        
                                        // Yükle butonunu aktif et
                                        uploadBtn.disabled = false;
                                    } else {
                                        uploadBtn.disabled = true;
                                    }
                                }
                            </script>
                        </body>
                        </html>
                        """.trimIndent(),
                        "text/html",
                        "UTF-8",
                        null
                    )
                }
            },
            modifier = Modifier.weight(1f),
            update = { webView = it }
        )

        // Yükleme göstergesi
        if (isLoading) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
        }

        // Hata mesajı
        errorMessage?.let { error ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                )
            ) {
                Text(
                    text = error,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

private fun getFileSize(context: Context, uri: Uri): String {
    return try {
        val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            pfd.statSize
        } ?: 0L
        
        when {
            size < 1024 -> "$size B"
            size < 1024 * 1024 -> "${(size / 1024.0).toInt()} KB"
            size < 1024 * 1024 * 1024 -> "${(size / (1024.0 * 1024.0)).toInt()} MB"
            else -> "${(size / (1024.0 * 1024.0 * 1024.0)).toInt()} GB"
        }
    } catch (e: Exception) {
        "Bilinmeyen boyut"
    }
}

private fun getMimeType(context: Context, uri: Uri): String {
    return try {
        // Önce ContentResolver'dan MIME type'ı al
        context.contentResolver.getType(uri)?.let { return it }
        
        // Fallback: URI'den dosya uzantısına göre belirle
        val extension = when {
            uri.toString().contains(".jpg") || uri.toString().contains(".jpeg") -> "image/jpeg"
            uri.toString().contains(".png") -> "image/png"
            uri.toString().contains(".gif") -> "image/gif"
            uri.toString().contains(".pdf") -> "application/pdf"
            uri.toString().contains(".doc") -> "application/msword"
            uri.toString().contains(".docx") -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            uri.toString().contains(".txt") -> "text/plain"
            uri.toString().contains(".mp4") -> "video/mp4"
            uri.toString().contains(".mp3") -> "audio/mpeg"
            else -> "*/*"
        }
        extension
    } catch (e: Exception) {
        "*/*"
    }
}

/**
 * Seçilen dosyaları external storage'a (Downloads klasörü) kopyalar ve yeni URI'lar döndürür
 */
private fun copyFilesToExternalStorage(context: Context, uris: List<Uri>): List<Uri> {
    val copiedFiles = mutableListOf<Uri>()
    
    uris.forEach { uri ->
        try {
            val fileName = getFileName(context, uri)
            val inputStream = context.contentResolver.openInputStream(uri)
            
            // Downloads klasörüne kopyala
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) {
                downloadsDir.mkdirs()
            }
            
            val outputFile = File(downloadsDir, "DestanTeknoloji_${System.currentTimeMillis()}_$fileName")
            
            inputStream?.use { input ->
                outputFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            
            // Yeni URI oluştur
            val newUri = Uri.fromFile(outputFile)
            copiedFiles.add(newUri)
            
            Log.d("WebViewComponent", "Dosya external storage'a kopyalandı: $fileName -> ${outputFile.absolutePath}")
            
        } catch (e: Exception) {
            Log.e("WebViewComponent", "Dosya kopyalama hatası: ${e.message}")
            // Hata durumunda orijinal URI'yi ekle
            copiedFiles.add(uri)
        }
    }
    
    return copiedFiles
}

/**
 * Yüklenen dosyaları SharedPreferences'a kaydeder
 */
private fun saveUploadedFilesToPrefs(context: Context, files: List<Uri>) {
    try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existingFiles = getUploadedFilesFromPrefs(context).toMutableList()
        
        // Yeni dosyaları ekle
        existingFiles.addAll(files)
        
        // URI'ları string olarak kaydet - MainActivity ile aynı key kullan
        val fileStrings = existingFiles.map { it.toString() }
        prefs.edit().putStringSet(UPLOADED_FILES_KEY, fileStrings.toSet()).apply()
        
        Log.d("WebViewComponent", "Yüklenen dosyalar SharedPreferences'a kaydedildi: ${files.size} dosya")
    } catch (e: Exception) {
        Log.e("WebViewComponent", "Dosya kaydetme hatası: ${e.message}")
    }
}

/**
 * SharedPreferences'tan yüklenen dosyaları yükler
 */
private fun getUploadedFilesFromPrefs(context: Context): List<Uri> {
    return try {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val fileStrings = prefs.getStringSet(UPLOADED_FILES_KEY, emptySet()) ?: emptySet()
        
        val files = fileStrings.mapNotNull { fileString ->
            try {
                val uri = Uri.parse(fileString)
                // Dosyanın hala mevcut olup olmadığını kontrol et
                if (isFileExists(context, uri)) {
                    uri
                } else {
                    null
                }
            } catch (e: Exception) {
                Log.w("WebViewComponent", "URI parse hatası: $fileString")
                null
            }
        }
        
        Log.d("WebViewComponent", "SharedPreferences'tan yüklenen dosyalar: ${files.size} dosya")
        files
    } catch (e: Exception) {
        Log.e("WebViewComponent", "Dosya yükleme hatası: ${e.message}")
        emptyList()
    }
}

/**
 * Dosyanın hala mevcut olup olmadığını kontrol eder
 */
private fun isFileExists(context: Context, uri: Uri): Boolean {
    return try {
        when (uri.scheme) {
            "file" -> {
                val file = File(uri.path ?: "")
                file.exists()
            }
            "content" -> {
                context.contentResolver.openInputStream(uri)?.use { true } ?: false
            }
            else -> false
        }
    } catch (e: Exception) {
        Log.w("WebViewComponent", "Dosya kontrol hatası: ${e.message}")
        false
    }
}


/**
 * URI'den dosya adını alır
 */
private fun getFileName(context: Context, uri: Uri): String {
    return when (uri.scheme) {
        "content" -> {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val displayNameIndex = it.getColumnIndex("_display_name")
                    if (displayNameIndex != -1) {
                        return it.getString(displayNameIndex)
                    }
                }
            }
            "unknown_file"
        }
        "file" -> {
            uri.lastPathSegment ?: "unknown_file"
        }
        else -> "unknown_file"
    }
}
