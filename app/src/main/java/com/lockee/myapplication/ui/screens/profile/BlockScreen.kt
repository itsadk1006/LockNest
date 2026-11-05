package com.lockee.myapplication.ui.screens.profile

object MemeProvider {
    private val memes = listOf(
        "Bruh… not even close.",
        "Bro really thought it would open 💀",
        "This app said: ‘Who are YOU again?’",
        "Wrong door, chief.",
        "Permission level: ✨Hahaha no✨"
    )

    fun randomMeme(): String {
        return memes.random()
    }
}
