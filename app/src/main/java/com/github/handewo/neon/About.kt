package com.github.handewo.neon

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/** Shows the app's version, license and links. Neon itself never opens a network connection. */
class AboutActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_about)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        findViewById<TextView>(R.id.about_version).text = getString(
            R.string.about_version,
            packageInfo.versionName ?: "",
            packageInfo.longVersionCode.toString()
        )

        setLink(R.id.about_source_link, R.string.about_url_source, R.id.about_source_address)
        setLink(R.id.about_issues_link, R.string.about_url_issues, R.id.about_issues_address)
        setLink(R.id.about_fdroid_link, R.string.about_url_fdroid, R.id.about_fdroid_address)
    }

    private val packageInfo: PackageInfo
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") packageManager.getPackageInfo(packageName, 0)
        }

    /**
     * Makes the row at [linkView] hand [url] to whichever app opens web links. The row shows
     * the address at [addressView], without the scheme, so there is only one place that
     * spells the address.
     */
    private fun setLink(linkView: Int, url: Int, addressView: Int) {
        val address = getString(url)
        findViewById<TextView>(addressView).text = address.removePrefix("https://")
        findViewById<View>(linkView).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(address)))
            } catch (e: ActivityNotFoundException) {
                // No app on the device can open web links, and there is nowhere to say so.
            }
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }
}
