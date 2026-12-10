package com.rtl66.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.TextView

class ChannelListAdapter(
    private val ctx: Context,
    private val items: List<ChannelItem>,
    private val favIds: Set<String>,
    private val onFavClick: (ChannelItem) -> Unit
) : BaseAdapter() {

    var activeId: String = ""
    var compact: Boolean = false
    private val d = ctx.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * d).toInt()

    override fun getCount(): Int = items.size
    override fun getItem(position: Int): ChannelItem = items[position]
    override fun getItemId(position: Int): Long = position.toLong()

    private class Holder(
        val row: LinearLayout,
        val badge: TextView,
        val title: TextView,
        val sub: TextView,
        val favBtn: TextView
    )

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view: View
        val holder: Holder

        if (convertView == null) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val badge = TextView(ctx).apply {
                textSize = 10f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#A1A1AA"))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#2B2B2B"))
                    cornerRadius = dp(8).toFloat()
                }
            }
            val meta = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = dp(10)
                    rightMargin = dp(6)
                }
            }
            val title = TextView(ctx).apply {
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#F1F5F9"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val sub = TextView(ctx).apply {
                textSize = 11f
                setTextColor(Color.parseColor("#93C5FD"))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            meta.addView(title)
            meta.addView(sub)

            val favBtn = TextView(ctx).apply {
                textSize = 17f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            }

            row.addView(badge)
            row.addView(meta)
            row.addView(favBtn)

            holder = Holder(row, badge, title, sub, favBtn)
            row.tag = holder
            view = row
        } else {
            view = convertView
            holder = view.tag as Holder
        }

        val item = items[position]
        val isPlaying = item.id == activeId
        val isFav = favIds.contains(item.id)

        val padV = if (compact) dp(6) else dp(9)
        val badgeSize = if (compact) dp(34) else dp(42)

        holder.row.setPadding(dp(10), padV, dp(8), padV)
        holder.row.background = GradientDrawable().apply {
            setColor(Color.parseColor(if (isPlaying) "#2563EB" else "#1E1E1E"))
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), Color.parseColor(if (isPlaying) "#3B82F6" else "#3A3A3A"))
        }

        holder.badge.layoutParams = LinearLayout.LayoutParams(badgeSize, badgeSize)
        holder.badge.text = item.type.tag

        holder.title.text = item.name
        holder.sub.text = if (isPlaying) "▶ CANLI • ${item.group}" else item.group
        holder.sub.setTextColor(Color.parseColor(if (isPlaying) "#E0F2FE" else "#93C5FD"))

        holder.favBtn.text = if (isFav) "★" else "☆"
        holder.favBtn.setTextColor(Color.parseColor(if (isFav) "#F59E0B" else "#A1A1AA"))
        holder.favBtn.setOnClickListener { onFavClick(item) }

        return view
    }
}
