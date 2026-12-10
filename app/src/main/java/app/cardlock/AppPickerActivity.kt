package app.cardlock

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Switch
import android.widget.TextView

/** Pick which apps one lock guards. Changes save as you flip each switch. */
class AppPickerActivity : Activity() {
    private class Row(val pkg: String, val label: String, val icon: Drawable)
    private class Holder(val icon: ImageView, val name: TextView, val sw: Switch)

    private lateinit var store: Store
    private lateinit var id: String
    private val all = ArrayList<Row>()
    private var shown: List<Row> = emptyList()
    private val selected = HashSet<String>()
    private lateinit var count: TextView
    private lateinit var adapter: BaseAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.style(this)
        val pid = intent.getStringExtra("id")
        if (pid == null) { finish(); return }
        id = pid
        store = Store(this)
        val p = store.get(id)
        if (p == null || p.locked) { finish(); return }
        selected.addAll(p.apps)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(this@AppPickerActivity, 20), Ui.dp(this@AppPickerActivity, 24), Ui.dp(this@AppPickerActivity, 20), 0)
        }
        col.put(Ui.label(this, "‹  Back", 16f, Ui.MUTED).apply { setOnClickListener { finish() } })
        col.put(Ui.label(this, "Apps for ${p.name}", 26f, Ui.TEXT, true), 16)
        count = Ui.label(this, "", 14f, Ui.MUTED)
        col.put(count, 4)
        val search = Ui.input(this, "Search apps")
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { filter(s.toString()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        col.put(search, 14)

        adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(i: Int) = shown[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, convert: View?, parent: ViewGroup): View {
                val h: Holder
                val v: View
                if (convert == null) {
                    val row = LinearLayout(this@AppPickerActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 10))
                    }
                    val ic = ImageView(this@AppPickerActivity)
                    row.addView(ic, LinearLayout.LayoutParams(Ui.dp(this@AppPickerActivity, 40), Ui.dp(this@AppPickerActivity, 40)))
                    val nm = Ui.label(this@AppPickerActivity, "", 16f).apply { setPadding(Ui.dp(context, 14), 0, Ui.dp(context, 8), 0) }
                    row.addView(nm, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    val sw = Switch(this@AppPickerActivity).also { Ui.tint(it) }
                    row.addView(sw)
                    h = Holder(ic, nm, sw)
                    row.tag = h
                    v = row
                } else { v = convert; h = convert.tag as Holder }
                val r = shown[i]
                h.icon.setImageDrawable(r.icon)
                h.name.text = r.label
                h.sw.setOnCheckedChangeListener(null)
                h.sw.isChecked = r.pkg in selected
                h.sw.setOnCheckedChangeListener { _, on -> toggle(r.pkg, on) }
                v.setOnClickListener { h.sw.toggle() }
                return v
            }
        }
        val list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            this.adapter = this@AppPickerActivity.adapter
            clipToPadding = false
            setPadding(0, 0, 0, Ui.dp(context, 24))
        }
        col.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = Ui.dp(this@AppPickerActivity, 8) })
        setContentView(col)
        updateCount()

        Thread {
            val pm = packageManager
            val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val rows = pm.queryIntentActivities(q, 0)
                .filter { it.activityInfo.packageName != packageName }
                .distinctBy { it.activityInfo.packageName }
                .map { Row(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                .sortedBy { it.label.lowercase() }
            runOnUiThread { all.addAll(rows); filter("") }
        }.start()
    }

    private fun toggle(pkg: String, on: Boolean) {
        if (on) selected.add(pkg) else selected.remove(pkg)
        store.update(id) { it.apps = HashSet(selected) }
        updateCount()
    }

    private fun updateCount() { count.text = "${selected.size} selected" }

    private fun filter(q: String) {
        val s = q.trim().lowercase()
        shown = if (s.isEmpty()) all else all.filter { it.label.lowercase().contains(s) }
        adapter.notifyDataSetChanged()
    }
}
