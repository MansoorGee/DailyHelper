package app.dailyhelper.features.callrecording

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.view.Menu
import android.view.MenuItem
import android.net.Uri
import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.dailyhelper.R
import app.dailyhelper.databinding.ActivityRecordingsBinding
import app.dailyhelper.ui.BaseActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File

class RecordingsActivity : BaseActivity() {
    companion object { const val DRIVE_PACKAGE = "com.google.android.apps.docs" }

    private lateinit var b: ActivityRecordingsBinding
    private var files: List<File> = emptyList()
    private var rows: List<Row> = emptyList()
    private var onlyUnknown = false
    private var askedPermissions = false

    /** One recording as shown: who it was with, and whether that number is not in Contacts. */
    private data class Row(val file: File, val who: String, val unknown: Boolean)

    private val namePermissions = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG)
    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        ContactNames.clearCache(); CallLogLookup.clearCache(); reload()
    }

    private fun missingNamePermissions() = namePermissions.filter {
        ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityRecordingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.list.layoutManager = LinearLayoutManager(this)
        b.list.adapter = adapter
        b.permissionBanner.setOnClickListener {
            val missing = missingNamePermissions()
            if (missing.any { !shouldShowRequestPermissionRationale(it) } && askedPermissions) {
                // Android stops showing the prompt after it was refused; open the app's settings instead.
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            } else {
                askedPermissions = true
                askPermissions.launch(missing.toTypedArray())
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ContactNames.clearCache()
        reload()
        if (!askedPermissions && missingNamePermissions().isNotEmpty()) {
            askedPermissions = true
            askPermissions.launch(missingNamePermissions().toTypedArray())
        }
    }
    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, R.string.drive_send_all).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        menu.add(0, 2, 1, R.string.only_unknown).setCheckable(true).setChecked(onlyUnknown)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        menu.add(0, 3, 2, R.string.delete_unknown).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            1 -> { sendToDrive(rows.map { it.file }); return true }
            2 -> { onlyUnknown = !onlyUnknown; item.isChecked = onlyUnknown; reload(); return true }
            3 -> { deleteUnknown(); return true }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun deleteUnknown() {
        val targets = buildRows(RecordingStore.list(this)).filter { it.unknown }.map { it.file }
        if (targets.isEmpty()) {
            MaterialAlertDialogBuilder(this).setMessage(R.string.no_unknown).setPositiveButton(android.R.string.ok, null).show()
            return
        }
        MaterialAlertDialogBuilder(this)
            .setMessage(getString(R.string.delete_unknown_confirm, targets.size))
            .setPositiveButton(R.string.delete) { _, _ -> targets.forEach { it.delete() }; reload() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun buildRows(list: List<File>): List<Row> {
        val contactsOk = ContactNames.hasPermission(this)
        return list.map { f ->
            var number = f.nameWithoutExtension.split("_").getOrNull(3)?.takeIf { it != "unknown" }
            var viaApp: String? = null
            if (number == null) CallLogLookup.find(this, f)?.let { number = it.number; viaApp = it.viaApp }
            val name = ContactNames.lookup(this, number)
            val base = name ?: number ?: viaApp?.let { getString(R.string.app_call, it) } ?: getString(R.string.unknown_number)
            val who = if (viaApp != null && (name != null || number != null)) "$base ($viaApp)" else base
            Row(f, who, unknown = contactsOk && name == null)
        }
    }

    private fun reload() {
        RecordingStore.cleanup(this)
        files = RecordingStore.list(this)
        rows = buildRows(files).let { all -> if (onlyUnknown) all.filter { it.unknown } else all }
        b.empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        b.permissionBanner.visibility = if (missingNamePermissions().isEmpty()) View.GONE else View.VISIBLE
        @Suppress("NotifyDataSetChanged") adapter.notifyDataSetChanged()
    }

    private fun uri(f: File) = FileProvider.getUriForFile(this, "$packageName.files", f)

    private fun play(f: File) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri(f), "audio/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { startActivity(i) }
    }

    private fun share(f: File) {
        val i = Intent(Intent.ACTION_SEND).setType("audio/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri(f))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, getString(R.string.share)))
    }

    /** Opens Google Drive's upload screen with the files; falls back to the normal share menu. */
    private fun sendToDrive(list: List<File>) {
        if (list.isEmpty()) return
        val uris = ArrayList<Uri>(list.map { uri(it) })
        val i = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).setType("audio/mp4")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (uris.size == 1) i.putExtra(Intent.EXTRA_STREAM, uris[0]) else i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        val drive = Intent(i).setPackage(DRIVE_PACKAGE)
        if (drive.resolveActivity(packageManager) != null) startActivity(drive)
        else startActivity(Intent.createChooser(i, getString(R.string.share)))
    }

    private fun options(f: File) {
        MaterialAlertDialogBuilder(this)
            .setTitle(f.nameWithoutExtension)
            .setItems(arrayOf(getString(R.string.play), getString(R.string.drive_send), getString(R.string.share), getString(R.string.delete))) { _, w ->
                when (w) {
                    0 -> play(f)
                    1 -> sendToDrive(listOf(f))
                    2 -> share(f)
                    3 -> MaterialAlertDialogBuilder(this)
                        .setMessage(R.string.delete_confirm)
                        .setPositiveButton(R.string.delete) { _, _ -> f.delete(); reload() }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }.show()
    }

    private val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = rows.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_recording, parent, false),
        ) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            val f = row.file
            val parts = f.nameWithoutExtension.split("_")
            val direction = if (parts.getOrNull(2) == "IN") getString(R.string.incoming) else getString(R.string.outgoing)
            holder.itemView.findViewById<TextView>(R.id.title).text = "$direction · ${row.who}"
            holder.itemView.findViewById<TextView>(R.id.tag).visibility = if (row.unknown) View.VISIBLE else View.GONE
            holder.itemView.findViewById<TextView>(R.id.subtitle).text =
                DateUtils.formatDateTime(
                    this@RecordingsActivity, f.lastModified(),
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR,
                ) + " · " + Formatter.formatShortFileSize(this@RecordingsActivity, f.length())
            holder.itemView.setOnClickListener { play(f) }
            holder.itemView.setOnLongClickListener { options(f); true }
            holder.itemView.findViewById<View>(R.id.more).setOnClickListener { options(f) }
        }
    }
}
