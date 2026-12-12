package com.canett.soundbar

import android.app.Application
import com.canett.soundbar.data.Store

class SoundBarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        I18n.init(this, Store.get(this).settings.value.language)
    }
}
