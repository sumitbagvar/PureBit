package com.sumitbagvar.purebit

import android.app.Application
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.Playlists
import com.sumitbagvar.purebit.engine.Engine
import com.sumitbagvar.purebit.player.PlayerHub

class PureBitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Engine.init(this)
        Playlists.init(this)
        Library.init(this)
        PlayerHub.init(this)
    }
}
