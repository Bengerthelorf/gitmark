package com.snaix.gitmark

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

class GitMark : Application() {
    lateinit var library: Library
        private set
    var github = GitHub()
    val pictures = Pictures()

    override fun onCreate() {
        super.onCreate()
        library = Library(this)
        AppCompatDelegate.setDefaultNightMode(library.mode)
    }
}
