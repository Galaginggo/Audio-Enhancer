package com.example.voiceenhancer

import android.app.AlertDialog
import android.graphics.Color
import android.media.MediaPlayer
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class RecordingsActivity : AppCompatActivity() {

    private lateinit var recyclerView: RecyclerView
    private lateinit var emptyText: TextView
    private lateinit var toolbar: Toolbar
    private lateinit var adapter: RecordingsAdapter
    private var mediaPlayer: MediaPlayer? = null
    private var currentlyPlayingPath: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_recordings)

        toolbar = findViewById(R.id.toolbar)
        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        toolbar.setNavigationOnClickListener { 
            if (::adapter.isInitialized && adapter.isSelectionMode) {
                adapter.exitSelectionMode()
            } else {
                finish()
            }
        }

        recyclerView = findViewById(R.id.recyclerView)
        emptyText = findViewById(R.id.emptyText)

        recyclerView.layoutManager = LinearLayoutManager(this)
        
        loadRecordings()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        if (::adapter.isInitialized && adapter.isSelectionMode) {
            val deleteItem = menu.add(Menu.NONE, 3, Menu.NONE, "Delete")
            deleteItem.setIcon(R.drawable.ic_delete)
            deleteItem.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)

            if (adapter.selectedFiles.size == 1) {
                menu.add(Menu.NONE, 1, Menu.NONE, "Rename")
                menu.add(Menu.NONE, 2, Menu.NONE, "View Details")
            }
            return true
        }
        return super.onCreateOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        val selectedFile = adapter.selectedFiles.firstOrNull()
        when (item.itemId) {
            1 -> selectedFile?.let { showRenameDialog(it) }
            2 -> selectedFile?.let { showDetailsDialog(it) }
            3 -> showDeleteMultipleDialog()
            android.R.id.home -> {
                if (adapter.isSelectionMode) {
                    adapter.exitSelectionMode()
                    return true
                }
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun loadRecordings() {
        val cacheDir = externalCacheDir ?: cacheDir
        val files = cacheDir.listFiles { _, name -> name.endsWith(".wav") }?.sortedByDescending { it.lastModified() } ?: emptyList()

        if (files.isEmpty()) {
            emptyText.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
        } else {
            emptyText.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            adapter = RecordingsAdapter(files.toMutableList())
            recyclerView.adapter = adapter
        }
    }

    private fun playRecording(file: File, position: Int) {
        if (currentlyPlayingPath == file.absolutePath) {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            } else {
                mediaPlayer?.start()
            }
            adapter.notifyItemChanged(position)
            return
        }

        mediaPlayer?.release()
        mediaPlayer = MediaPlayer().apply {
            try {
                setDataSource(file.absolutePath)
                prepare()
                start()
                currentlyPlayingPath = file.absolutePath
                adapter.notifyDataSetChanged()
                setOnCompletionListener {
                    currentlyPlayingPath = null
                    adapter.notifyDataSetChanged()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun showRenameDialog(file: File) {
        val builder = AlertDialog.Builder(this)
        builder.setTitle("Rename Recording")
        val input = EditText(this)
        input.inputType = InputType.TYPE_CLASS_TEXT
        input.setText(file.nameWithoutExtension)
        builder.setView(input)
        builder.setPositiveButton("OK") { _, _ ->
            val newName = input.text.toString()
            if (newName.isNotEmpty()) {
                val newFile = File(file.parent, "$newName.wav")
                if (file.renameTo(newFile)) {
                    adapter.exitSelectionMode()
                    loadRecordings()
                }
            }
        }
        builder.setNegativeButton("Cancel", null)
        builder.show()
    }

    private fun showDetailsDialog(file: File) {
        val date = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(file.lastModified()))
        val size = String.format(Locale.getDefault(), "%.2f MB", file.length() / (1024.0 * 1024.0))
        AlertDialog.Builder(this).setTitle("Details").setMessage("Name: ${file.name}\nDate: $date\nSize: $size").setPositiveButton("Close", null).show()
    }

    private fun showDeleteMultipleDialog() {
        val count = adapter.selectedFiles.size
        AlertDialog.Builder(this).setTitle("Delete Multiple").setMessage("Delete $count selected files?").setPositiveButton("Delete") { _, _ ->
            adapter.selectedFiles.forEach { it.delete() }
            adapter.exitSelectionMode()
            loadRecordings()
        }.setNegativeButton("Cancel", null).show()
    }

    override fun onDestroy() {
        super.onDestroy()
        mediaPlayer?.release()
    }

    inner class RecordingsAdapter(private val files: MutableList<File>) : RecyclerView.Adapter<RecordingsAdapter.ViewHolder>() {
        val selectedFiles = mutableSetOf<File>()
        var isSelectionMode = false

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val cardContainer: CardView = view.findViewById(R.id.cardContainer)
            val txtName: TextView = view.findViewById(R.id.txtName)
            val txtDetails: TextView = view.findViewById(R.id.txtDetails)
            val imgPlayPause: ImageView = view.findViewById(R.id.imgPlayPause)
            val imgEnhancedIndicator: ImageView = view.findViewById(R.id.imgEnhancedIndicator)

            fun bind(file: File) {
                txtName.text = file.nameWithoutExtension
                val date = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(file.lastModified()))
                val size = String.format(Locale.getDefault(), "%.1f MB", file.length() / (1024.0 * 1024.0))
                txtDetails.text = "$date | $size"

                // Show magic wand only if filename contains "_enhanced"
                imgEnhancedIndicator.visibility = if (file.name.contains("_enhanced")) View.VISIBLE else View.GONE

                if (selectedFiles.contains(file)) {
                    cardContainer.setCardBackgroundColor(Color.LTGRAY)
                } else {
                    cardContainer.setCardBackgroundColor(Color.WHITE)
                }

                if (currentlyPlayingPath == file.absolutePath) {
                    imgPlayPause.setImageResource(if (mediaPlayer?.isPlaying == true) R.drawable.ic_pause else R.drawable.ic_play)
                } else {
                    imgPlayPause.setImageResource(R.drawable.ic_play)
                }

                itemView.setOnClickListener {
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        if (isSelectionMode) {
                            toggleSelection(files[pos])
                        } else {
                            playRecording(files[pos], pos)
                        }
                    }
                }

                itemView.setOnLongClickListener {
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION && !isSelectionMode) {
                        enterSelectionMode(files[pos])
                    }
                    true
                }
            }
        }

        private fun toggleSelection(file: File) {
            if (selectedFiles.contains(file)) {
                selectedFiles.remove(file)
                if (selectedFiles.isEmpty()) exitSelectionMode()
            } else {
                selectedFiles.add(file)
            }
            updateSelectionUI()
            notifyDataSetChanged()
        }

        private fun enterSelectionMode(file: File) {
            isSelectionMode = true
            selectedFiles.add(file)
            updateSelectionUI()
            notifyDataSetChanged()
        }

        fun exitSelectionMode() {
            isSelectionMode = false
            selectedFiles.clear()
            toolbar.title = "Recordings"
            invalidateOptionsMenu()
            notifyDataSetChanged()
        }

        private fun updateSelectionUI() {
            toolbar.title = "${selectedFiles.size} Selected"
            invalidateOptionsMenu()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_recording, parent, false)
        )
        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(files[position])
        override fun getItemCount() = files.size
    }
}