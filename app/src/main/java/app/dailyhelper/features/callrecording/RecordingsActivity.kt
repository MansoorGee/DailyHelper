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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityRecordingsBinding.inflate(layoutInflater)
        setContentView(b.root)
        setSupportActionBar(b.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        b.list.layoutManager = LinearLayoutManager(this)
        b.list.adapter = adapter
    }

    override fun onResume() { super.onResume(); reload() }
    override fun onSupportNavigateUp(): Boolean { finish(); return true }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, R.string.drive_send_all).setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == 1) { sendToDrive(files); return true }
        return super.onOptionsItemSelected(item)
    }

    private fun reload() {
        RecordingStore.cleanup(this)
        files = RecordingStore.list(this)
        b.empty.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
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
        override fun getItemCount() = files.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = object : RecyclerView.ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_recording, parent, false),
        ) {}

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val f = files[position]
            val parts = f.nameWithoutExtension.split("_")
            val direction = if (parts.getOrNull(2) == "IN") getString(R.string.incoming) else getString(R.string.outgoing)
            val number = parts.getOrNull(3)?.takeIf { it != "unknown" }
            val who = ContactNames.lookup(this@RecordingsActivity, number) ?: number ?: getString(R.string.unknown_number)
            holder.itemView.findViewById<TextView>(R.id.title).text = "$direction · $who"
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
