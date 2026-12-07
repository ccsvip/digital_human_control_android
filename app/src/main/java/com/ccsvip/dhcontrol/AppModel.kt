package com.ccsvip.dhcontrol

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.ccsvip.dhcontrol.client.Client

class AppModel(app: Application) : AndroidViewModel(app) {
    val client = Client(app)

    override fun onCleared() {
        client.shutdown()
    }
}
