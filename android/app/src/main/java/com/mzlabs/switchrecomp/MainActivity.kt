package com.mzlabs.switchrecomp

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var statusText: TextView
    private lateinit var gamePathText: TextView
    private lateinit var dockedCheck: CheckBox
    private lateinit var fps60Check: CheckBox
    private lateinit var touchCheck: CheckBox
    private lateinit var launchBtn: Button

    private var activeGameName = "SwitchGame"
    private var activeCodeSo = ""
    private var activeDataDir = ""

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) importGameFolder(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "SwitchRecomp Android"
            textSize = 26f
            setTextColor(0xFF00E5FF.toInt())
        }
        val subtitle = TextView(this).apply {
            text = "SwitchRecomp by MZ Labs • Android Port (ARM64)"
            textSize = 14f
            setTextColor(0xFFA0AAB8.toInt())
            setPadding(0, 8, 0, 32)
        }

        gamePathText = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFFE0E6ED.toInt())
            setPadding(0, 0, 0, 16)
        }

        statusText = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF8BE9FD.toInt())
            setPadding(0, 0, 0, 24)
        }

        dockedCheck = CheckBox(this).apply { text = "Docked Mode (1080p)"; isChecked = true }
        fps60Check = CheckBox(this).apply { text = "60 FPS Limit"; isChecked = true }
        touchCheck = CheckBox(this).apply { text = "Show On-Screen Controls"; isChecked = true }

        val importBtn = Button(this).apply {
            text = "Select Recompiled Game Folder (<Game>_data)"
            setOnClickListener { pickFolder.launch(null) }
        }

        launchBtn = Button(this).apply {
            text = "Launch Game"
            gravity = Gravity.CENTER
            setOnClickListener { launchGame() }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(gamePathText)
        root.addView(statusText)
        root.addView(dockedCheck)
        root.addView(fps60Check)
        root.addView(touchCheck)
        root.addView(importBtn)
        root.addView(launchBtn)
        scroll.addView(root)
        setContentView(scroll)

        detectInstalledGame()
    }

    private fun detectInstalledGame() {
        val nativeDir = File(applicationInfo.nativeLibraryDir)
        val bundledSo = File(nativeDir, "libswr_game.so")
        val gamesRoot = File(filesDir, "games")
        val prefs = getSharedPreferences("swr_prefs", MODE_PRIVATE)
        val savedName = prefs.getString("game_name", null)
        val savedData = prefs.getString("data_dir", null)

        val foundSo = when {
            bundledSo.exists() -> bundledSo.absolutePath
            else -> nativeDir.listFiles()?.firstOrNull { it.name.endsWith("_code.so") }?.absolutePath ?: ""
        }

        activeCodeSo = foundSo
        if (savedName != null && savedData != null && File(savedData).exists()) {
            activeGameName = savedName
            activeDataDir = savedData
        } else {
            val fallbackData = File(gamesRoot, "SwitchGame_data")
            activeDataDir = if (fallbackData.exists()) fallbackData.absolutePath + "/" else ""
        }

        val ready = activeCodeSo.isNotEmpty() && activeDataDir.isNotEmpty()
        gamePathText.text = "Code module: ${if (activeCodeSo.isNotEmpty()) File(activeCodeSo).name else "Not bundled (place libswr_game.so in jniLibs/arm64-v8a)"}\nData folder: ${if (activeDataDir.isNotEmpty()) activeDataDir else "Not imported yet"}"
        statusText.text = if (ready) "Ready to launch." else "Select your <Game>_data folder (containing exefs/ and romfs/) to import."
        launchBtn.isEnabled = ready
    }

    private fun importGameFolder(treeUri: Uri) {
        val doc = DocumentFile.fromTreeUri(this, treeUri) ?: return
        val folderName = doc.name ?: "SwitchGame_data"
        activeGameName = folderName.removeSuffix("_data")
        val destDir = File(File(filesDir, "games"), folderName)
        statusText.text = "Importing $folderName..."
        launchBtn.isEnabled = false

        Thread {
            copyDocTree(doc, destDir)
            val dataPath = destDir.absolutePath.trimEnd('/') + "/"
            getSharedPreferences("swr_prefs", MODE_PRIVATE).edit()
                .putString("game_name", activeGameName)
                .putString("data_dir", dataPath)
                .apply()
            runOnUiThread { detectInstalledGame() }
        }.start()
    }

    private fun copyDocTree(src: DocumentFile, dst: File) {
        if (!dst.exists()) dst.mkdirs()
        for (child in src.listFiles()) {
            val name = child.name ?: continue
            if (child.isDirectory) {
                copyDocTree(child, File(dst, name))
            } else if (child.isFile) {
                contentResolver.openInputStream(child.uri)?.use { input ->
                    FileOutputStream(File(dst, name)).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
    }

    private fun launchGame() {
        val exePath = File(File(filesDir, "games"), activeGameName).absolutePath
        val intent = Intent(this, GameActivity::class.java).apply {
            putExtra("exe_path", exePath)
            putExtra("code_so", activeCodeSo)
            putExtra("data_dir", activeDataDir)
            putExtra("docked", dockedCheck.isChecked)
            putExtra("fps_limit", if (fps60Check.isChecked) 60 else 0)
            putExtra("show_touch", touchCheck.isChecked)
        }
        startActivity(intent)
    }
}
