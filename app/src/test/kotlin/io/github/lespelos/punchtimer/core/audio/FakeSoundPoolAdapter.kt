package io.github.lespelos.punchtimer.core.audio

class FakeSoundPoolAdapter : SoundPoolAdapter {
    val loadedResIds = mutableListOf<Int>()
    val playedSoundIds = mutableListOf<Int>()
    private val issuedSoundIds = mutableListOf<Int>()
    private var onLoadComplete: ((soundId: Int, status: Int) -> Unit)? = null
    private var nextSoundId = 1

    override fun load(rawResId: Int): Int {
        val id = nextSoundId++
        loadedResIds += rawResId
        issuedSoundIds += id
        return id
    }

    override fun play(soundId: Int) {
        playedSoundIds += soundId
    }

    override fun setOnLoadCompleteListener(listener: (soundId: Int, status: Int) -> Unit) {
        onLoadComplete = listener
    }

    /** Completes every load issued so far, in issue order, with [status] (0 = success). */
    fun completeAllLoads(status: Int = 0) {
        issuedSoundIds.forEach { onLoadComplete?.invoke(it, status) }
    }

    /** Completes a single load by its issue order (0 = first `load()` call). */
    fun completeLoad(
        index: Int,
        status: Int = 0,
    ) {
        onLoadComplete?.invoke(issuedSoundIds[index], status)
    }
}
