package com.fastaccess.provider.tasks.version

import android.app.IntentService
import android.content.Intent
import android.widget.Toast
import com.fastaccess.App
import com.fastaccess.BuildConfig
import com.fastaccess.R
import com.fastaccess.helper.RxHelper
import com.fastaccess.provider.rest.RestProvider

/**
 * Created by Kosh on 09 Jun 2017, 9:02 PM
 */
class CheckVersionService : IntentService("CheckVersionService") {
    override fun onHandleIntent(p0: Intent?) {
        // update check disabled
    }
}
