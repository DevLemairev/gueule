package com.example.boiteason

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Cible de partage « Grande Bouche », proposée en premier dans le sélecteur
 * de partage. Héberge le son sur un service de dépôt de fichiers anonyme
 * (Catbox, sans compte), puis ouvre l'appli SMS avec un message contenant
 * un lien https (cliquable dans les SMS) vers la page GitHub Pages de
 * Grande Bouche, qui permet au destinataire d'ajouter le son à sa liste.
 *
 * Limite Android : une intention SMS ne permet pas de joindre directement
 * un fichier audio ; le son est donc hébergé en ligne et transporté par le
 * lien que le message contient.
 */
class ShareActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        val fileName = intent.getStringExtra("file_name") ?: "son.mp3"
        val soundName = intent.getStringExtra("sound_name")
            ?: fileName.substringBeforeLast('.')
        val smiley = intent.getStringExtra("smiley") ?: ""
        if (uri == null) {
            Toast.makeText(this, "Partage audio uniquement", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val progress = AlertDialog.Builder(this)
            .setTitle("Partage via Grande Bouche")
            .setMessage("Hébergement du son et préparation du SMS…")
            .setCancelable(false)
            .create()
        progress.show()

        thread {
            var error: String? = null
            var audioUrl: String? = null
            try {
                val tmp = File(cacheDir, "share_${System.currentTimeMillis()}_$fileName")
                contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                } ?: throw Exception("Fichier illisible")
                audioUrl = uploadToFileHost(tmp)
                tmp.delete()
            } catch (e: Exception) {
                error = e.message ?: "Erreur inattendue"
            }
            handler.post {
                progress.dismiss()
                if (error == null && audioUrl != null) {
                    openSmsComposer(audioUrl!!, soundName, smiley)
                } else {
                    Toast.makeText(
                        this@ShareActivity,
                        "Partage impossible : $error",
                        Toast.LENGTH_LONG
                    ).show()
                }
                finish()
            }
        }
    }

    /** Envoi multipart anonyme vers Catbox ; retourne l'URL publique du fichier. */
    private fun uploadToFileHost(file: File): String {
        val boundary = "----GrandeBouche${System.currentTimeMillis()}"
        val conn = URL("https://catbox.moe/user/api.php").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        conn.outputStream.use { out ->
            fun field(name: String, value: String) {
                out.write("--$boundary\r\n".toByteArray())
                out.write("Content-Disposition: form-data; name=\"$name\"\r\n\r\n".toByteArray())
                out.write("$value\r\n".toByteArray())
            }
            field("reqtype", "fileupload")
            out.write("--$boundary\r\n".toByteArray())
            out.write(
                "Content-Disposition: form-data; name=\"fileToUpload\"; filename=\"${file.name}\"\r\n".toByteArray()
            )
            out.write("Content-Type: application/octet-stream\r\n\r\n".toByteArray())
            file.inputStream().use { input -> input.copyTo(out) }
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }
        val code = conn.responseCode
        val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
            .bufferedReader().use { it.readText() }.trim()
        if (code !in 200..299 || !body.startsWith("http")) {
            throw Exception("Serveur de fichiers (HTTP $code)")
        }
        return body
    }

    /**
     * Ouvre l'appli SMS avec un message portant le lien https du son.
     * Un lien https est cliquable dans les applis SMS (contrairement à un
     * protocole custom gueule://). La page GitHub Pages correspondante ouvre
     * Grande Bouche, qui télécharge le son et le propose à l'ajout.
     */
    private fun openSmsComposer(audioUrl: String, soundName: String, smiley: String) {
        fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        val smileyPart = if (smiley.isBlank()) "" else "&smiley=${enc(smiley)}"
        val webLink = "https://devlemairev.github.io/gueule/add?audio=${enc(audioUrl)}&name=${enc(soundName)}$smileyPart"
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("sms:")).apply {
            putExtra("sms_body", "$soundName via Grande Bouche : $webLink")
        }
        try {
            // L'utilisateur choisit le destinataire dans son appli SMS.
            startActivity(smsIntent)
        } catch (e: Exception) {
            // Pas d'appli SMS : proposer de partager le lien par un autre moyen.
            val fallback = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, webLink)
            }
            startActivity(Intent.createChooser(fallback, "Partager le lien du son"))
        }
    }
}
