package com.canett.soundbar

import android.app.Application
import com.canett.soundbar.data.Store
import com.canett.soundbar.stage.Stage

class SoundBarApp : Application() {
    override fun onCreate() {
        super.onCreate()
        I18n.init(this, Store.get(this).settings.value.language)
        Stage.init(this)
    }
}
