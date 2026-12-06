package com.iris.localai.voice

import com.iris.localai.I18n
import com.iris.localai.R
import com.iris.localai.agent.workspace.StorageLayout
import com.iris.localai.data.DownloadSources
import com.iris.localai.data.ModelDirs
import com.iris.localai.data.ModelStorage
import android.content.Context
import android.os.StatFs
import com.iris.localai.data.DownloadSource
import com.iris.localai.data.Format
import com.iris.localai.util.io.HttpDownload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import kotlin.coroutines.coroutineContext

enum class VoiceKind { ASR, TTS }

/** A downloadable voice model: a pinned Hugging Face repo revision and the files we need from it. */
enum class VoicePack(val id: String, val kind: VoiceKind, val title: String, val blurb: String) {
    ASR_SENSEVOICE("sense-voice-int8", VoiceKind.ASR, "SenseVoice Small", I18n.s(R.string.voice_80950b)),
    ASR_PARAFORMER("paraformer-zh-int8", VoiceKind.ASR, I18n.s(R.string.voice_66f8a9), I18n.s(R.string.voice_d3afd9)),
    ASR_QWEN3("qwen3-asr-0.6b-int8", VoiceKind.ASR, "Qwen3-ASR 0.6B", I18n.s(R.string.voice_618272)),
    ASR_ZIPFORMER_CTC("zipformer-ctc-zh-int8-2025-07-03", VoiceKind.ASR, I18n.s(R.string.voice_b091cf), I18n.s(R.string.voice_2e1e7e)),
    TTS_KOKORO("kokoro-int8-multi-lang-v1_1", VoiceKind.TTS, I18n.s(R.string.voice_163e32), I18n.s(R.string.voice_36f40b)),
    TTS_KOKORO_HQ("kokoro-multi-lang-v1_1", VoiceKind.TTS, I18n.s(R.string.voice_15f869), I18n.s(R.string.voice_4645e0)),
    TTS_MELO("vits-melo-tts-zh_en", VoiceKind.TTS, I18n.s(R.string.voice_03ace1), I18n.s(R.string.voice_b0fd88)),
    // 3.2.0: ZONOS3-Mini (llama.cpp zonos3 + mtmd mmproj, Q8_0), spoken through ZonosNative; 女声 / 男声 = its two Chinese voices.
    TTS_ZONOS3("zonos3-mini-q8", VoiceKind.TTS, I18n.s(R.string.v320_zonos_title), I18n.s(R.string.v320_zonos_blurb));

    /** Single-voice packs: the speaker id is ignored. */
    val singleSpeaker: Boolean get() = this != TTS_KOKORO && this != TTS_KOKORO_HQ && this != TTS_ZONOS3

    /** 3.2.0: only a 女声 / 男声 choice, no 音色编号 slider. */
    val genderOnly: Boolean get() = this == TTS_ZONOS3

    val manifestAsset: String get() = "voice/$id.json"

    companion object {
        fun byId(id: String): VoicePack? = entries.firstOrNull { it.id == id }

        /**
         * 3.2.3 vc330：三个非商用语音包（Piper 小雅、Matcha 标贝、ZipVoice）已从应用里移除。
         * 旧版装过的文件夹在启动时静默删掉（[VoiceModelStore.purgeRemoved]）。
         */
        val REMOVED_IDS = listOf("vits-piper-zh_CN-xiao_ya-medium", "matcha-icefall-zh-baker", "zipvoice-distill-int8-zh-en")
    }
}

/**
 * Pack manifest (bundled asset). Files normally come from a pinned Hugging Face revision through
 * the chosen mirror; an entry with [Entry.url] is fetched from that absolute URL instead (GitHub
 * releases, for files not on Hugging Face) and is then checked against its SHA-256. A pack may
 * also ship as one [Archive] (.tar.bz2), downloaded resumably, verified, then unpacked.
 */
@Serializable
internal data class Manifest(
    val repo: String = "",
    val revision: String = "",
    val files: List<Entry> = emptyList(),
    val archive: Archive? = null,
) {
    @Serializable
    data class Entry(val path: String, val size: Long, val url: String? = null, val sha256: String? = null)

    @Serializable
    data class Archive(
        val url: String,
        val size: Long,
        val sha256: String,
        /** Leading directory inside the tarball, removed on extraction ("name/"). */
        val strip: String = "",
        /** Paths (after [strip]) starting with any of these are skipped (test wavs, READMEs). */
        val skip: List<String> = emptyList(),
        /** Files that must exist after extraction. */
        val required: List<String> = emptyList(),
    )

    /** Bytes to download. */
    val totalBytes: Long get() = files.sumOf { it.size } + (archive?.size ?: 0L)
}

sealed interface PackState {
    data object NotInstalled : PackState
    data class Downloading(val downloaded: Long, val total: Long) : PackState {
        val fraction: Float get() = if (total > 0) (downloaded.toDouble() / total).toFloat() else 0f
    }
    /** Archive downloaded; unpacking (no byte progress). */
    data object Extracting : PackState
    data object Installed : PackState
    data class Failed(val message: String) : PackState
}

/**
 * Downloads voice models file-by-file from a pinned revision (resumable with HTTP Range,
 * verified by size). A pack is usable only after every file is complete and a marker is
 * written, so a half-finished download is never loaded.
 * like the text models ([com.iris.localai.data.ModelDirs]) new packs go to the public
 * `Download/IRIDIS/voice` when 全部文件访问 is granted, else to the app-specific `files/voice`;
 * an installed pack is found in either ([VoiceDirs]).
 */
class VoiceModelStore(private val context: Context) {

    // 3.3.4：下载 Job 放在单例里，模型页和语音设置页共用，离开页面/两处同时点不会重复下载或取消不到。
    private val jobs = java.util.concurrent.ConcurrentHashMap<VoicePack, kotlinx.coroutines.Job>()
    fun start(scope: kotlinx.coroutines.CoroutineScope, p: VoicePack, source: DownloadSource) {
        synchronized(jobs) {
            if (jobs[p]?.isActive == true) return
            jobs[p] = scope.launch { runCatching { download(p, source) } }
        }
    }
    fun cancel(p: VoicePack) { jobs.remove(p)?.cancel() }

    private val json = Json { ignoreUnknownKeys = true }
    /** App-specific folder (pre-2.1.1 location, and the fallback without 全部文件访问). */
    val privateRoot: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "voice").apply { mkdirs() }

    /** Re-evaluated on every call, so granting 全部文件访问 later switches new downloads to the shared folder. */
    fun location(): ModelDirs.Location = ModelStorage.location(privateRoot, StorageLayout.VOICE)

    /** Where new packs are written right now. */
    val root: File get() = location().dir

    private val _states = MutableStateFlow(VoicePack.entries.associateWith { stateOnDisk(it) })
    val states: StateFlow<Map<VoicePack, PackState>> = _states.asStateFlow()

    /** The installed copy of [pack] (shared or private), else where a download of it goes now. */
    fun dir(pack: VoicePack): File = location().let { VoiceDirs.packDir(it.listDirs, it.dir, pack.id, MARKER) }
    fun isInstalled(pack: VoicePack) = File(dir(pack), MARKER).exists()

    /**
     * The pack of [kind] to use: the user's choice if installed, else the first installed one.
     * Answered from the in-memory state (kept in sync by download/delete), so UI code can call
     * it freely without touching the disk.
     */
    fun active(kind: VoiceKind, preferredId: String): VoicePack? {
        val st = _states.value
        fun ok(p: VoicePack) = p.kind == kind && st[p] == PackState.Installed
        return VoicePack.byId(preferredId)?.takeIf(::ok) ?: VoicePack.entries.firstOrNull(::ok)
    }
    fun totalBytes(pack: VoicePack): Long = manifest(pack).totalBytes

    private val manifests = java.util.concurrent.ConcurrentHashMap<VoicePack, Manifest>()

    /** Bundled asset, parsed once. */
    private fun manifest(pack: VoicePack): Manifest = manifests.getOrPut(pack) {
        context.assets.open(pack.manifestAsset).use { json.decodeFromString(Manifest.serializer(), it.readBytes().decodeToString()) }
    }

    private fun stateOnDisk(pack: VoicePack): PackState =
        if (isInstalled(pack)) PackState.Installed else PackState.NotInstalled

    suspend fun download(pack: VoicePack, source: DownloadSource) = withContext(Dispatchers.IO) {
        this@VoiceModelStore.source = source
        val m = manifest(pack)
        val dir = dir(pack).apply { mkdirs() }
        val free = StatFs(dir.absolutePath).availableBytes
        val archiveFile = File(dir, ARCHIVE)
        val have = m.files.sumOf { e -> File(dir, e.path).takeIf { it.exists() }?.length() ?: 0L } +
            (if (m.archive != null) (HttpDownload.partFile(archiveFile).takeIf { it.exists() }?.length() ?: 0L) else 0L)
        // An archive needs room for itself plus its unpacked content (≈1.6× for these models).
        val need = m.totalBytes - have + (m.archive?.size?.times(16)?.div(10) ?: 0L) + 64L * 1024 * 1024
        try {
            if (free < need) {
                throw IOException(I18n.s(R.string.data_9c1de2, Format.bytes(need), Format.bytes(free)))
            }
            var done = have
            publish(pack, PackState.Downloading(done, m.totalBytes))
            for (entry in m.files) {
                coroutineContext.ensureActive()
                val target = File(dir, entry.path)
                if (target.exists() && target.length() == entry.size) continue
                target.parentFile?.mkdirs()
                val url = entry.url ?: "${com.iris.localai.data.DownloadSources.HF}/${m.repo}/resolve/${m.revision}/${encodePath(entry.path)}"
                val before = done - (HttpDownload.partFile(target).takeIf { it.exists() }?.length() ?: 0L)
                fetch(url, target, entry.size) { got ->
                    done = before + got
                    publish(pack, PackState.Downloading(done, m.totalBytes))
                }
                entry.sha256?.let { verify(target, it) }
                done = before + entry.size
            }
            m.archive?.let { a ->
                if (!File(dir, ARCHIVE_DONE).exists()) {
                    val before = done - (HttpDownload.partFile(archiveFile).takeIf { it.exists() }?.length() ?: 0L)
                    if (!(archiveFile.exists() && archiveFile.length() == a.size)) { // killed while unpacking: reuse it
                        fetch(a.url, archiveFile, a.size) { got ->
                            done = before + got
                            publish(pack, PackState.Downloading(done, m.totalBytes))
                        }
                    }
                    publish(pack, PackState.Extracting)
                    verify(archiveFile, a.sha256)
                    TarBz2.extract(archiveFile, dir, a.strip, a.skip)
                    val missing = a.required.filterNot { File(dir, it).exists() }
                    if (missing.isNotEmpty()) throw IOException(I18n.s(R.string.voice_f59128, missing.joinToString()))
                    File(dir, ARCHIVE_DONE).writeText(a.sha256)
                    archiveFile.delete()
                }
            }
            File(dir, MARKER).writeText(m.revision.ifEmpty { "1" })
            publish(pack, PackState.Installed)
        } catch (t: Throwable) {
            publish(pack, if (t is kotlinx.coroutines.CancellationException) stateOnDisk(pack) else PackState.Failed(t.message ?: I18n.s(R.string.data_65e200)))
            throw t
        }
    }

    /** A corrupt (or tampered-with) file is deleted so the next attempt fetches it again. */
    private fun verify(file: File, sha256: String) {
        val got = Sha256.of(file)
        if (!got.equals(sha256, ignoreCase = true)) {
            file.delete()
            throw IOException(I18n.s(R.string.voice_077027, file.name))
        }
    }

    /** 删掉已移除语音包（[VoicePack.REMOVED_IDS]）留在磁盘上的文件夹；尽力而为、不报错。 */
    fun purgeRemoved() {
        runCatching {
            val dirs = (location().listDirs + privateRoot).distinct()
            for (d in dirs) for (id in VoicePack.REMOVED_IDS) {
                val f = File(d, id)
                if (f.exists()) runCatching { f.deleteRecursively() }
            }
        }
    }

    fun delete(pack: VoicePack) {
        publish(pack, PackState.NotInstalled) // first, so nothing picks the pack while it is being removed
        location().listDirs.forEach { File(it, pack.id).deleteRecursively() }
    }

    private fun publish(pack: VoicePack, s: PackState) = _states.update { it + (pack to s) }

    /** Hugging Face files go through the download sources (自动 / 魔搭 / hf-mirror / HF, falling through). */
    @Volatile private var source: DownloadSource = DownloadSource.AUTO

    private suspend fun fetch(url: String, target: File, expected: Long, onBytes: (Long) -> Unit) {
        DownloadSources.fetchAny(
            DownloadSources.resolve(url, source), target, expected, onBytes,
            fetch = { u, t, e, b -> HttpDownload.fetchOnce(u, t, e, b) }, attemptsPerSource = 3,
        )
    }

    internal companion object {
        /** Percent-encodes each path segment (file names such as "!v/Mr serious" contain spaces). */
        fun encodePath(path: String): String = path.split('/').joinToString("/") { seg ->
            java.net.URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }

        const val MARKER = ".complete"
        const val ARCHIVE = ".archive.tar.bz2"
        const val ARCHIVE_DONE = ".archive-extracted"
        const val PART = ".part"
    }
}

/** where a voice pack lives across the shared and private folders. Pure, unit-tested. */
object VoiceDirs {
    /** First folder of [dirs] with a complete [id] (its [marker] present), else `writeDir/id`. */
    fun packDir(dirs: List<File>, writeDir: File, id: String, marker: String): File =
        dirs.map { File(it, id) }.firstOrNull { File(it, marker).exists() } ?: File(writeDir, id)
}
