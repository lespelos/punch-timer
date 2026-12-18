package io.github.lespelos.punchtimer.core.feedback

class FakeSpeechAdapter : SpeechAdapter {
    val announcements = mutableListOf<Announcement>()

    override fun speak(announcement: Announcement) {
        announcements += announcement
    }
}
