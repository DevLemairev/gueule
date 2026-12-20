package com.example.boiteason

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.abs

data class SoundInfo(
    val fileName: String,
    val name: String,
    val smiley: String,
    val speed: Float = 1f
)

/**
 * Grande Bouche — boîte à sons : écran unique.
 * - Liste scrollable des sons (bouton de lecture, sélecteur de vitesse,
 *   partage, édition, suppression) avec pied de page fixe « Partager l'appli ».
 * - Ajout : téléchargement d'un son du catalogue EN LIGNE, ENREGISTREMENT
 *   avec le micro (blanc en tête retiré) ou IMPORT d'un fichier audio local ;
 *   puis nom (obligatoire) + smiley (optionnel).
 * - À la première installation, deux sons sont fournis : « Rire méchant »
 *   et « Gong ».
 * - Partage d'un son : vers les applis classiques ou via Grande Bouche, qui
 *   prépare un SMS avec un lien https permettant au destinataire d'ajouter
 *   le son (smiley inclus).
 * - Les boutons de lecture superposent les sons ; le sélecteur de vitesse
 *   arrête tous les sons en cours avant de lancer le sien.
 * - Fichiers et métadonnées stockés dans le stockage privé de l'appli.
 */
class MainActivity : Activity() {

    private lateinit var soundsContainer: LinearLayout
    private lateinit var emptyView: TextView
    private val handler = Handler(Looper.getMainLooper())

    /** Lecteurs actifs : plusieurs sons peuvent jouer en même temps. */
    private val mediaPlayers = mutableListOf<MediaPlayer>()

    // --- Enregistrement micro (PCM via AudioRecord) ---
    private val recordHandler = Handler(Looper.getMainLooper())
    private var audioRecord: AudioRecord? = null
    private var recordThread: Thread? = null
    private var recordBuffer = ByteArrayOutputStream()
    private var recordSampleRate = 44100
    private var recordStopRequested = false
    private var recordDialog: AlertDialog? = null
    private var recordTimerText: TextView? = null
    private var recordStartTime = 0L

    private val recordTick = object : Runnable {
        override fun run() {
            val elapsed = (System.currentTimeMillis() - recordStartTime) / 1000
            recordTimerText?.text = String.format("%02d:%02d", elapsed / 60, elapsed % 60)
            recordHandler.postDelayed(this, 500)
        }
    }

    /** Répertoire privé de l'appli contenant les fichiers audio. */
    private val soundsDir: File by lazy {
        File(filesDir, "sounds").apply { mkdirs() }
    }

    /** Métadonnées (nom + smiley + vitesse) des sons, stockées en JSON. */
    private val metaFile: File by lazy { File(filesDir, "sounds.json") }

    /** Vitesses de lecture proposées : (valeur, libellé). */
    private val SPEEDS = listOf(
        0.25f to "x0,25",
        0.5f to "x0,5",
        1f to "x1",
        1.5f to "x1,5",
        2f to "x2",
        2.5f to "x2,5",
        3f to "x3"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
            setBackgroundColor(0xFFFFCA28.toInt()) // jaune du fond de l'icône
        }

        val density = resources.displayMetrics.density

        // En-tête en style lien (comme le pied de page), avec l'icône de
        // l'appli après le dernier mot « son ».
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 12)
            setOnClickListener { showAddDialog() }
        }
        val headerText = TextView(this).apply {
            text = "＋ Ajouter un son"
            setTextColor(0xFFC62828.toInt())
            textSize = 18f
        }
        val headerIcon = ImageView(this).apply {
            setImageResource(R.mipmap.ic_gueule)
            layoutParams = LinearLayout.LayoutParams(
                (28 * density).toInt(), (28 * density).toInt()
            ).apply { marginStart = (8 * density).toInt() }
        }
        header.addView(headerText)
        header.addView(headerIcon)
        root.addView(header)
        root.addView(darkBar())

        emptyView = TextView(this).apply {
            text = "Aucun son pour le moment.\nAppuyez sur « Ajouter un son » pour commencer."
            gravity = Gravity.CENTER
            setTextColor(0xFF4A0E0E.toInt())
            setPadding(0, 48, 0, 48)
        }

        soundsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Liste scrollable : prend toute la place entre le bouton d'ajout
        // et le pied de page fixe.
        val scrollContent = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollContent.addView(emptyView)
        scrollContent.addView(soundsContainer)
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        scroll.addView(scrollContent)
        root.addView(scroll)

        // Pied de page fixe : toujours visible, même liste longue.
        root.addView(darkBar())
        val shareAppLink = TextView(this).apply {
            text = "Partager l'appli"
            setTextColor(0xFFC62828.toInt())
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
            setOnClickListener { shareApp() }
        }
        root.addView(shareAppLink)

        setContentView(root)

        ensureDefaultSounds()
        refreshList()
        handleIncomingLink()
    }

    override fun onDestroy() {
        recordHandler.removeCallbacks(recordTick)
        recordStopRequested = true
        try { audioRecord?.stop() } catch (e: Exception) { }
        audioRecord?.release()
        audioRecord = null

        mediaPlayers.toList().forEach { player ->
            try { player.release() } catch (e: Exception) { }
        }
        mediaPlayers.clear()
        super.onDestroy()
    }

    /** Barre horizontale de la couleur du fond de bouche de l'icône. */
    private fun darkBar(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            (4 * resources.displayMetrics.density).toInt()
        )
        setBackgroundColor(0xFF4A0E0E.toInt())
    }

    // ---------- Partage de l'appli (pied de page) ----------

    /** Ouvre le partage standard avec le texte d'installation et le lien
     *  direct vers l'APK de la dernière release. */
    private fun shareApp() {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "Pour installer Grande Bouche, téléchargez l'APK, ouvrez le fichier " +
                    "et autorisez l'installation :\n" +
                    "https://github.com/DevLemairev/gueule/releases/download/v1.7.3/gueule-1.7.3.apk"
            )
        }
        startActivity(Intent.createChooser(intent, "Partager l'appli"))
    }

    // ---------- Sons par défaut (première installation) ----------

    /** Copie les sons fournis avec l'appli au premier lancement. */
    private fun ensureDefaultSounds() {
        if (metaFile.exists()) return // installation déjà initialisée
        val defaults = listOf(
            Triple(R.raw.son_rire_mechant, "son_204704.mp3", "Rire méchant"),
            Triple(R.raw.son_gong, "son_519359.mp3", "Gong")
        )
        val sounds = mutableListOf<SoundInfo>()
        defaults.forEach { (resId, fileName, label) ->
            try {
                val outFile = File(soundsDir, fileName)
                resources.openRawResource(resId).use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                sounds.add(SoundInfo(fileName, label, ""))
            } catch (e: Exception) { }
        }
        if (sounds.isNotEmpty()) saveSounds(sounds)
    }

    // ---------- Liste des sons ----------

    private fun refreshList() {
        soundsContainer.removeAllViews()
        val sounds = loadSounds()
        emptyView.visibility = if (sounds.isEmpty()) View.VISIBLE else View.GONE
        sounds.forEach { sound -> soundsContainer.addView(makeRow(sound)) }
    }

    /** Libellé affiché : smiley + nom, ou nom seul si pas de smiley. */
    private fun displayLabel(sound: SoundInfo): String =
        if (sound.smiley.isEmpty()) sound.name else "${sound.smiley}  ${sound.name}"

    private fun makeRow(sound: SoundInfo): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            // Marge verticale pour ne pas coller les lignes entre elles.
            val rowMargin = (4 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = rowMargin
                bottomMargin = rowMargin
            }
        }

        // Vitesse courante de la ligne (modifiable via le sélecteur).
        var currentSpeed = sound.speed

        // Hauteur commune aux boutons de lecture et d'action.
        val rowHeight = (48 * resources.displayMetrics.density).toInt()

        val playButton = Button(this).apply {
            text = displayLabel(sound)
            setTextColor(0xFFFFFFFF.toInt())
            setBackgroundResource(R.drawable.bg_button_round)
            elevation = 2f
            layoutParams = LinearLayout.LayoutParams(0, rowHeight, 1f)
            // La lecture par bouton superpose les sons sans en arrêter d'autres.
            setOnClickListener { playSound(sound.copy(speed = currentSpeed), stopOthers = false) }
        }

        // Sélecteur de vitesse, entre lecture et partage.
        val speedSpinner = Spinner(this).apply {
            // Largeur fixe : juste assez pour le libellé et la flèche,
            // avec le layout compact speed_spinner_item (peu de padding).
            layoutParams = LinearLayout.LayoutParams(
                (72 * resources.displayMetrics.density).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            adapter = ArrayAdapter(
                this@MainActivity,
                R.layout.speed_spinner_item,
                SPEEDS.map { it.second }
            ).apply {
                setDropDownViewResource(R.layout.speed_spinner_item)
            }
            val currentIndex = SPEEDS.indexOfFirst { it.first == sound.speed }.let { if (it < 0) 2 else it }
            setSelection(currentIndex, false)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val newSpeed = SPEEDS[position].first
                    if (newSpeed != currentSpeed) {
                        currentSpeed = newSpeed
                        val updated = loadSounds().map {
                            if (it.fileName == sound.fileName) it.copy(speed = newSpeed) else it
                        }
                        saveSounds(updated)
                        // La sélection d'une vitesse arrête TOUS les sons en
                        // cours puis lance celui-ci immédiatement.
                        playSound(sound.copy(speed = newSpeed), stopOthers = true)
                    }
                }

                override fun onNothingSelected(parent: AdapterView<*>?) { }
            }
        }

        val shareButton = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_share)
            setBackgroundResource(R.drawable.bg_icon_button_round)
            elevation = 1f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, rowHeight)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Partager ${sound.name}"
            setOnClickListener { shareSound(sound) }
        }

        val editButton = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_edit)
            setBackgroundResource(R.drawable.bg_icon_button_round)
            elevation = 1f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, rowHeight)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Modifier ${sound.name}"
            setOnClickListener { editSound(sound) }
        }

        val deleteButton = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_delete)
            setBackgroundResource(R.drawable.bg_icon_button_round)
            elevation = 1f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, rowHeight)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Supprimer ${sound.name}"
            setOnClickListener { confirmDelete(sound) }
        }

        row.addView(playButton)
        row.addView(speedSpinner)
        row.addView(shareButton)
        row.addView(editButton)
        row.addView(deleteButton)
        return row
    }

    // ---------- Édition d'un son (nom / smiley) ----------

    private fun editSound(sound: SoundInfo) {
        val input = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 0)
        }
        val nameInput = EditText(this).apply {
            hint = "Nom du son (obligatoire)"
            setText(sound.name)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val smileyInput = EditText(this).apply {
            hint = "Smiley (optionnel, ex : 😀)"
            setText(sound.smiley)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        input.addView(nameInput)
        input.addView(smileyInput)

        AlertDialog.Builder(this)
            .setTitle("Modifier le son")
            .setView(input)
            .setPositiveButton("Enregistrer") { _, _ ->
                val name = nameInput.text.toString().trim()
                val smiley = smileyInput.text.toString().trim()
                if (name.isEmpty()) {
                    Toast.makeText(this, "Le nom est obligatoire", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val updated = loadSounds().map {
                    if (it.fileName == sound.fileName) it.copy(name = name, smiley = smiley) else it
                }
                saveSounds(updated)
                refreshList()
                Toast.makeText(this, "Son modifié !", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    // ---------- Lecture (plusieurs sons simultanés possibles) ----------

    /**
     * Lance un son. Si [stopOthers] est vrai, arrête d'abord tous les sons en
     * cours ; sinon les lectures se superposent (même le même son plusieurs
     * fois).
     */
    private fun playSound(sound: SoundInfo, stopOthers: Boolean) {
        if (stopOthers) {
            mediaPlayers.toList().forEach { player ->
                try { player.release() } catch (e: Exception) { }
            }
            mediaPlayers.clear()
        }
        try {
            val file = File(soundsDir, sound.fileName)
            val player = MediaPlayer()
            mediaPlayers.add(player)
            player.setDataSource(file.absolutePath)
            player.setOnPreparedListener {
                if (sound.speed != 1f) {
                    try {
                        val params = it.playbackParams
                        params.setSpeed(sound.speed)
                        it.playbackParams = params
                    } catch (e: Exception) {
                        // Vitesse non supportée par l'appareil : lecture à x1.
                    }
                }
                it.start()
            }
            player.setOnCompletionListener { completed ->
                completed.release()
                mediaPlayers.remove(completed)
            }
            player.setOnErrorListener { errorPlayer, _, _ ->
                Toast.makeText(this, "Lecture impossible", Toast.LENGTH_SHORT).show()
                errorPlayer.release()
                mediaPlayers.remove(errorPlayer)
                true
            }
            // prepareAsync : ne bloque pas le thread principal.
            player.prepareAsync()
        } catch (e: Exception) {
            Toast.makeText(this, "Lecture impossible : ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Partage d'un son ----------

    private fun mimeTypeFor(fileName: String): String =
        when (fileName.substringAfterLast('.').lowercase()) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "m4a" -> "audio/mp4"
            "ogg" -> "audio/ogg"
            else -> "audio/*"
        }

    /**
     * Ouvre le sélecteur de partage système (mail, WhatsApp, etc.) avec,
     * en tête de liste, la cible « Grande Bouche » qui prépare un SMS avec
     * lien.
     */
    private fun shareSound(sound: SoundInfo) {
        val file = File(soundsDir, sound.fileName)
        if (!file.exists()) {
            Toast.makeText(this, "Fichier introuvable", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val mime = mimeTypeFor(file.name)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val gueuleIntent = Intent(this, ShareActivity::class.java).apply {
                action = Intent.ACTION_SEND
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra("file_name", file.name)
                putExtra("sound_name", sound.name)
                putExtra("smiley", sound.smiley)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Partager « ${sound.name} »")
            chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(gueuleIntent))
            // Exclure les applis de messagerie du sélecteur : elles recevraient
            // le fichier audio en pièce jointe (note vocale) au lieu du lien.
            // Le partage par SMS passe uniquement par la cible « Grande Bouche ».
            val smsComponents = packageManager.queryIntentActivities(
                Intent(Intent.ACTION_SENDTO, Uri.parse("sms:")),
                PackageManager.MATCH_ALL
            ).mapNotNull { resolveInfo ->
                val info = resolveInfo.activityInfo
                ComponentName(info.packageName, info.name)
            }.toTypedArray()
            chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, smsComponents)
            startActivity(chooser)
        } catch (e: Exception) {
            Toast.makeText(this, "Partage impossible : ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Réception d'un son via lien ----------

    /**
     * Si l'appli est ouverte via un lien de partage, télécharge le son.
     * Accepte le protocole custom gueule://add (depuis la page de secours)
     * et le lien https devlemairev.github.io/gueule/add (App Link, cliquable
     * dans les SMS).
     */
    private fun handleIncomingLink() {
        val data = intent.data ?: return
        val isGueuleScheme = data.scheme == "gueule" && data.host == "add"
        val isWebLink = data.scheme == "https"
            && data.host == "devlemairev.github.io"
            && data.path?.startsWith("/gueule/add") == true
        if (!isGueuleScheme && !isWebLink) return
        val audioUrl = data.getQueryParameter("audio")
        if (audioUrl.isNullOrBlank()) {
            Toast.makeText(this, "Lien de partage invalide", Toast.LENGTH_LONG).show()
            return
        }
        val name = data.getQueryParameter("name")?.takeIf { it.isNotBlank() } ?: "Son partagé"
        val smiley = data.getQueryParameter("smiley") ?: ""
        downloadSharedSound(audioUrl, name, smiley)
    }

    private fun downloadSharedSound(audioUrl: String, name: String, smiley: String) {
        val cleanUrl = audioUrl.substringBefore('?')
        val ext = cleanUrl.substringAfterLast('.', "")
            .takeIf { it.length in 1..5 && it.all { c -> c.isLetterOrDigit() } } ?: "mp3"
        val tmpFile = File(soundsDir, "tmp_shared_${System.currentTimeMillis()}.$ext")
        val progress = AlertDialog.Builder(this)
            .setTitle("Réception d'un son")
            .setMessage("Téléchargement du son partagé…")
            .setCancelable(false)
            .create()
        progress.show()
        thread {
            var error: String? = null
            try {
                val conn = URL(audioUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 60000
                conn.instanceFollowRedirects = true
                // Certains hébergeurs rejettent les requêtes sans User-Agent
                // de navigateur ou ferment la connexion prématurément.
                conn.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 GrandeBouche/1.7"
                )
                conn.setRequestProperty("Accept", "*/*")
                conn.connect()
                val code = conn.responseCode
                if (code !in 200..299) throw Exception("HTTP $code")
                conn.getInputStream().use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (e: Exception) {
                android.util.Log.e("GrandeBouche", "Échec du téléchargement de $audioUrl", e)
                error = "${e.javaClass.simpleName}: ${e.message}"
                tmpFile.delete()
            }
            handler.post {
                progress.dismiss()
                if (error == null && tmpFile.exists() && tmpFile.length() > 0L) {
                    askNameAndSmiley(tmpFile, name, "partage_${System.currentTimeMillis()}.$ext", smiley)
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "Réception impossible : $error",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // ---------- Suppression ----------

    private fun confirmDelete(sound: SoundInfo) {
        AlertDialog.Builder(this)
            .setTitle("Supprimer le son")
            .setMessage("Supprimer « ${displayLabel(sound)} » ?\nLe fichier audio sera définitivement effacé.")
            .setPositiveButton("Supprimer") { _, _ ->
                File(soundsDir, sound.fileName).delete()
                saveSounds(loadSounds().filter { it.fileName != sound.fileName })
                refreshList()
                Toast.makeText(this, "Son supprimé", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    // ---------- Ajout : choix de la source ----------

    private fun showAddDialog() {
        val choices = arrayOf(
            "Télécharger depuis la bibliothèque",
            "Enregistrer avec le micro",
            "Choisir un fichier audio local"
        )
        AlertDialog.Builder(this)
            .setTitle("Ajouter un son")
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> showCatalogDialog()
                    1 -> checkMicroPermissionThenRecord()
                    2 -> pickLocalAudio()
                }
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    // ---------- Ajout par téléchargement ----------

    private fun showCatalogDialog() {
        val labels = SoundCatalog.SOUNDS.map { it.label }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choisir un son à télécharger")
            .setItems(labels) { _, which -> downloadSound(SoundCatalog.SOUNDS[which]) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun downloadSound(catalogSound: SoundCatalog.CatalogSound) {
        val progress = AlertDialog.Builder(this)
            .setTitle("Téléchargement…")
            .setMessage(catalogSound.label)
            .setCancelable(false)
            .create()
        progress.show()

        val tmpFile = File(soundsDir, "tmp_${catalogSound.id}.mp3")
        thread {
            var error: String? = null
            try {
                val conn = URL(catalogSound.url).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                conn.instanceFollowRedirects = true
                conn.connect()
                val code = conn.responseCode
                if (code !in 200..299) throw Exception("HTTP $code")
                conn.getInputStream().use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                }
            } catch (e: Exception) {
                error = e.message ?: "Erreur réseau"
                tmpFile.delete()
            }
            handler.post {
                progress.dismiss()
                if (error == null && tmpFile.exists() && tmpFile.length() > 0L) {
                    askNameAndSmiley(tmpFile, catalogSound.label, "son_${catalogSound.id}.mp3")
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "Échec du téléchargement : $error",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // ---------- Ajout par fichier audio local ----------

    private fun pickLocalAudio() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        try {
            startActivityForResult(intent, REQ_PICK_AUDIO)
        } catch (e: Exception) {
            Toast.makeText(this, "Aucun sélecteur de fichiers disponible", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_PICK_AUDIO && resultCode == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            val displayName = queryDisplayName(uri) ?: "son.audio"
            val ext = displayName.substringAfterLast('.', "")
                .takeIf { it.length in 1..5 && it.all { c -> c.isLetterOrDigit() } }
                ?: extFromMime(data.type ?: contentResolver.getType(uri)) ?: "mp3"
            val defaultName = displayName.substringBeforeLast('.')
            importLocalAudio(uri, ext, defaultName)
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        var result: String? = null
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) result = cursor.getString(index)
        }
        return result
    }

    private fun extFromMime(mime: String?): String? = when (mime?.substringAfterLast('/')) {
        "mpeg" -> "mp3"
        "wav", "x-wav" -> "wav"
        "mp4" -> "m4a"
        "ogg" -> "ogg"
        else -> null
    }

    /** Copie le fichier choisi dans le stockage de l'appli, puis le nomme. */
    private fun importLocalAudio(uri: Uri, ext: String, defaultName: String) {
        val tmpFile = File(soundsDir, "tmp_local_${System.currentTimeMillis()}.$ext")
        val progress = AlertDialog.Builder(this)
            .setTitle("Import du son")
            .setMessage("Copie du fichier local…")
            .setCancelable(false)
            .create()
        progress.show()
        thread {
            var error: String? = null
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    tmpFile.outputStream().use { output -> input.copyTo(output) }
                } ?: throw Exception("Fichier illisible")
            } catch (e: Exception) {
                error = e.message ?: "Erreur de lecture"
                tmpFile.delete()
            }
            handler.post {
                progress.dismiss()
                if (error == null && tmpFile.exists() && tmpFile.length() > 0L) {
                    askNameAndSmiley(tmpFile, defaultName, "local_${System.currentTimeMillis()}.$ext")
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "Import impossible : $error",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    // ---------- Ajout par enregistrement micro ----------

    private fun checkMicroPermissionThenRecord() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startRecording()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startRecording()
            } else {
                Toast.makeText(
                    this,
                    "Permission micro refusée : enregistrement impossible",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun startRecording() {
        var sampleRate = 44100
        var minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            sampleRate = 16000
            minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
        }
        if (minBuf <= 0) {
            Toast.makeText(this, "Micro non disponible sur cet appareil", Toast.LENGTH_LONG).show()
            return
        }
        recordSampleRate = sampleRate

        val rec = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, 4096)
        )
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            Toast.makeText(this, "Impossible d'initialiser le micro", Toast.LENGTH_LONG).show()
            return
        }

        recordBuffer.reset()
        recordStopRequested = false
        audioRecord = rec
        try {
            rec.startRecording()
        } catch (e: Exception) {
            rec.release()
            audioRecord = null
            Toast.makeText(
                this,
                "Impossible de démarrer l'enregistrement : ${e.message}",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        // Lecture du micro en arrière-plan : on garde le PCM brut (signal
        // audio 16 bits little-endian) pour pouvoir rogner le silence en
        // tête une fois l'enregistrement terminé.
        recordThread = thread {
            val buffer = ByteArray(maxOf(minBuf, 4096))
            while (!recordStopRequested) {
                val read = try {
                    rec.read(buffer, 0, buffer.size)
                } catch (e: Exception) {
                    -1
                }
                if (read > 0) {
                    synchronized(recordBuffer) { recordBuffer.write(buffer, 0, read) }
                } else if (read < 0) {
                    break
                }
            }
        }

        showRecordingDialog()
    }

    private fun showRecordingDialog() {
        val timer = TextView(this).apply {
            text = "00:00"
            textSize = 32f
            gravity = Gravity.CENTER
            setPadding(48, 24, 48, 24)
        }
        recordTimerText = timer
        val stopButton = Button(this).apply {
            text = "Terminer l'enregistrement"
        }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(timer)
            addView(
                stopButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        recordDialog = AlertDialog.Builder(this)
            .setTitle("Enregistrement…")
            .setMessage("Parlez ou faites du bruit près du micro.\nLe blanc en début d'enregistrement sera retiré.")
            .setView(layout)
            .setCancelable(false)
            .create()
        recordDialog?.show()
        stopButton.setOnClickListener { stopRecording() }

        recordStartTime = System.currentTimeMillis()
        recordHandler.post(recordTick)
    }

    private fun stopRecording() {
        recordHandler.removeCallbacks(recordTick)
        recordDialog?.dismiss()
        recordDialog = null
        recordTimerText = null

        recordStopRequested = true
        try { audioRecord?.stop() } catch (e: Exception) { }
        audioRecord?.release()
        audioRecord = null
        try { recordThread?.join(1000) } catch (e: InterruptedException) { }
        recordThread = null

        val pcm = synchronized(recordBuffer) { recordBuffer.toByteArray() }
        if (pcm.size < 2048) {
            Toast.makeText(this, "Enregistrement trop court : non conservé", Toast.LENGTH_SHORT).show()
            return
        }

        // Rogne le blanc en tête, puis écrit un fichier WAV (PCM 16 bits mono).
        val trimmed = trimLeadingSilence(pcm, recordSampleRate)
        val tmpWav = File(soundsDir, "tmp_rec_${System.currentTimeMillis()}.wav")
        try {
            writeWav(tmpWav, trimmed, recordSampleRate)
        } catch (e: Exception) {
            tmpWav.delete()
            Toast.makeText(this, "Erreur lors de l'enregistrement du fichier", Toast.LENGTH_LONG).show()
            return
        }

        askNameAndSmiley(tmpWav, "Mon enregistrement", "rec_${System.currentTimeMillis()}.wav")
    }

    /** Échantillon 16 bits little-endian à l'index donné (en échantillons). */
    private fun pcmShortAt(pcm: ByteArray, index: Int): Int {
        val lo = pcm[index * 2].toInt() and 0xFF
        val hi = pcm[index * 2 + 1].toInt() shl 8
        return (hi or lo).toShort().toInt()
    }

    /** Supprime le silence au début du signal PCM (blanc avant le son). */
    private fun trimLeadingSilence(pcm: ByteArray, sampleRate: Int): ByteArray {
        val sampleCount = pcm.size / 2
        if (sampleCount < sampleRate / 10) return pcm

        var peak = 0
        for (i in 0 until sampleCount) {
            val a = abs(pcmShortAt(pcm, i))
            if (a > peak) peak = a
        }
        if (peak < 300) return pcm // quasi silencieux : on ne coupe rien

        // Seuil : 5 % du pic, avec un plancher pour ignorer le bruit de fond.
        val threshold = maxOf(300, peak * 5 / 100)
        var first = -1
        for (i in 0 until sampleCount) {
            if (abs(pcmShortAt(pcm, i)) >= threshold) {
                first = i
                break
            }
        }
        if (first <= 0) return pcm

        val margin = (sampleRate * 0.02).toInt() // 20 ms de marge avant l'attaque
        val start = maxOf(0, first - margin)
        if (start == 0) return pcm

        val out = ByteArray((sampleCount - start) * 2)
        System.arraycopy(pcm, start * 2, out, 0, out.size)
        return out
    }

    /** Écrit un fichier WAV (PCM 16 bits, mono) à partir de données PCM brutes. */
    private fun writeWav(file: File, pcm: ByteArray, sampleRate: Int) {
        file.outputStream().use { out ->
            fun writeIntLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v ushr 8) and 0xFF)
                out.write((v ushr 16) and 0xFF)
                out.write((v ushr 24) and 0xFF)
            }
            fun writeShortLE(v: Int) {
                out.write(v and 0xFF)
                out.write((v ushr 8) and 0xFF)
            }
            out.write("RIFF".toByteArray())
            writeIntLE(36 + pcm.size)
            out.write("WAVE".toByteArray())
            out.write("fmt ".toByteArray())
            writeIntLE(16)   // taille du chunk fmt
            writeShortLE(1)  // format PCM
            writeShortLE(1)  // mono
            writeIntLE(sampleRate)
            writeIntLE(sampleRate * 2) // octets par seconde
            writeShortLE(2)  // alignement de bloc
            writeShortLE(16) // bits par échantillon
            out.write("data".toByteArray())
            writeIntLE(pcm.size)
            out.write(pcm)
        }
    }

    // ---------- Nom + smiley (commun aux plusieurs sources) ----------

    private fun askNameAndSmiley(
        tmpFile: File,
        defaultName: String,
        finalFileName: String,
        defaultSmiley: String = ""
    ) {
        val input = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 0)
        }
        val nameInput = EditText(this).apply {
            hint = "Nom du son (obligatoire)"
            setText(defaultName)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        val smileyInput = EditText(this).apply {
            hint = "Smiley (optionnel, ex : 😀)"
            setText(defaultSmiley)
            inputType = InputType.TYPE_CLASS_TEXT
        }
        input.addView(nameInput)
        input.addView(smileyInput)

        AlertDialog.Builder(this)
            .setTitle("Nommer le son")
            .setView(input)
            .setPositiveButton("Ajouter") { _, _ ->
                val name = nameInput.text.toString().trim()
                val smiley = smileyInput.text.toString().trim() // optionnel
                if (name.isEmpty()) {
                    tmpFile.delete()
                    Toast.makeText(this, "Le nom est obligatoire : son non ajouté", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val existing = loadSounds().filter { it.name == name }
                if (existing.isNotEmpty()) {
                    // Un son porte déjà ce nom : demander confirmation avant
                    // de le remplacer (l'ancien fichier sera effacé).
                    AlertDialog.Builder(this)
                        .setTitle("Son déjà existant")
                        .setMessage("Un son nommé « $name » existe déjà dans votre liste.\nLe remplacer par celui-ci ?")
                        .setPositiveButton("Remplacer") { _, _ ->
                            existing.forEach { old -> File(soundsDir, old.fileName).delete() }
                            saveSounds(loadSounds().filter { it.name != name })
                            saveNewSound(tmpFile, finalFileName, name, smiley)
                        }
                        .setNegativeButton("Annuler") { _, _ -> tmpFile.delete() }
                        .show()
                } else {
                    saveNewSound(tmpFile, finalFileName, name, smiley)
                }
            }
            .setNegativeButton("Annuler") { _, _ -> tmpFile.delete() }
            .setOnCancelListener { tmpFile.delete() }
            .show()
    }

    /** Renomme le fichier temporaire et l'ajoute à la liste des sons. */
    private fun saveNewSound(tmpFile: File, finalFileName: String, name: String, smiley: String) {
        val finalFile = File(soundsDir, finalFileName)
        if (!tmpFile.renameTo(finalFile)) {
            Toast.makeText(this, "Erreur lors de l'enregistrement du fichier", Toast.LENGTH_LONG).show()
            tmpFile.delete()
            return
        }
        val sounds = loadSounds()
        sounds.add(SoundInfo(finalFile.name, name, smiley))
        saveSounds(sounds)
        refreshList()
        Toast.makeText(this, "Son ajouté !", Toast.LENGTH_SHORT).show()
    }

    // ---------- Persistance des métadonnées ----------

    private fun loadSounds(): MutableList<SoundInfo> {
        if (!metaFile.exists()) return mutableListOf()
        return try {
            val arr = JSONArray(metaFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SoundInfo(
                    o.getString("file"),
                    o.getString("name"),
                    o.optString("smiley", ""),
                    o.optDouble("speed", 1.0).toFloat()
                )
            }.toMutableList()
        } catch (e: Exception) {
            mutableListOf()
        }
    }

    private fun saveSounds(list: List<SoundInfo>) {
        val arr = JSONArray()
        list.forEach { sound ->
            arr.put(
                JSONObject()
                    .put("file", sound.fileName)
                    .put("name", sound.name)
                    .put("smiley", sound.smiley)
                    .put("speed", sound.speed.toDouble())
            )
        }
        metaFile.writeText(arr.toString())
    }

    private companion object {
        const val REQ_RECORD_AUDIO = 1001
        const val REQ_PICK_AUDIO = 1002
    }
}
