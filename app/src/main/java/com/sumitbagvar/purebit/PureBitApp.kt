package com.sumitbagvar.purebit

import android.app.Application
import com.sumitbagvar.purebit.data.Lang
import com.sumitbagvar.purebit.data.Library
import com.sumitbagvar.purebit.data.Playlists
import com.sumitbagvar.purebit.dsp.Spatial
import com.sumitbagvar.purebit.engine.Engine
import com.sumitbagvar.purebit.engine.EverywhereService
import com.sumitbagvar.purebit.player.PlayerHub

class PureBitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Lang.init(this)
        Spatial.bank = runCatching { Spatial.read(resources.openRawResource(R.raw.space).use { it.readBytes() }) }.getOrNull()
        Engine.init(this)
        Playlists.init(this)
        Library.init(this)
        PlayerHub.init(this)
        EverywhereService.recover(this)
    }
}
