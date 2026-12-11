package com.jumpropecounter

import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import kotlin.math.abs

class HistoryFragment : Fragment() {

    private lateinit var historySummary: TextView
    private lateinit var historyScroll: ScrollView
    private lateinit var historyList: LinearLayout

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_history, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        historySummary = view.findViewById(R.id.history_summary)
        historyScroll = view.findViewById(R.id.history_scroll)
        historyList = view.findViewById(R.id.history_list)

        (activity as? MainActivity)?.setTopbarTitle(getString(R.string.history_title))

        refreshHistory()
    }

    private fun refreshHistory() {
        historyList.removeAllViews()

        val sessions = HistoryStore.loadSessions(requireContext())

        val totalJumps = sessions.sumOf { it.jumps }
        historySummary.text = getString(R.string.history_summary, sessions.size, totalJumps)

        if (sessions.isEmpty()) {
            val emptyView = TextView(requireContext()).apply {
                text = getString(R.string.history_empty)
                setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appMutedText))
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, 48, 0, 48)
            }
            historyList.addView(emptyView)
            return
        }

        // I measure the width of the widest text among all entries (duration + speed):
        // so the right column has the same width in every row and the values
        // align between entries (in every language, without a hard-coded fixed width)
        val paint = android.text.TextPaint().apply {
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
        }
        var maxRightWidthPx = 0
        for (session in sessions) {
            val duration = getString(R.string.history_duration, session.formattedDuration)
            val speed = getString(R.string.history_speed, session.jumpsPerMinute.toInt())
            val w = paint.measureText(duration).coerceAtLeast(paint.measureText(speed))
            maxRightWidthPx = w.toInt().coerceAtLeast(maxRightWidthPx)
        }
        val density = resources.displayMetrics.density
        // The available width for the entries: the ScrollView is already
        // reduced by 16dp margins on each side, and during the first layout
        // the list may not be measured yet (fallback: screen width - 32dp)
        val listWidthPx = if (historyList.width > 0) {
            historyList.width
        } else {
            resources.displayMetrics.widthPixels - (32 * density).toInt()
        }
        val minRightWidthPx = (110 * density).toInt()
        val rightColumnWidthPx = (maxRightWidthPx.coerceAtLeast(minRightWidthPx) + 8 * density).toInt()

        for (session in sessions) {
            historyList.addView(createHistoryItemView(session, rightColumnWidthPx, listWidthPx))
        }
    }

    private fun createHistoryItemView(
        session: SessionRecord,
        rightColumnWidthPx: Int,
        listWidthPx: Int
    ): View {
        val context = requireContext()
        val density = resources.displayMetrics.density
        // Swipe distance (px) beyond which the entry is deleted on release
        val swipeThresholdPx = (48 * density).toInt()

        // Swipe container: the red delete background with the trash icon
        // sits BELOW the entry; dragging the entry sideways reveals it.
        // IMPORTANT: its height is measured on the CONTENT (the entry), not
        // on the delete background (a shape drawable with no intrinsic size
        // would measure 0 and make the container invisible, with MATCH_PARENT
        // width because FrameLayout keeps the largest child's width).
        val swipeContainer = FrameLayout(context).apply {
            // Fixed width (the list's width, already reduced by the 16dp
            // margins): FrameLayout measures its width from the largest
            // child, and the delete background (a shape drawable with no
            // intrinsic size) would measure 0 and collapse the container
            val params = LinearLayout.LayoutParams(
                listWidthPx.coerceAtLeast(1),
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 8, 0, 0)
            layoutParams = params
        }

        // Delete background: the entry background shape tinted with the
        // error color, with a white trash icon near each END edge. It fills the
        // container (which matches the entry's size)
        val deleteBackground = FrameLayout(context).apply {
            val bg = requireContext().getDrawable(R.drawable.history_item_bg)
            bg?.setTintList(android.content.res.ColorStateList.valueOf(
                ThemeManager.resolveThemeColor(requireContext(), R.attr.appError)
            ))
            setBackground(bg)
            // Two trash icons, one near each END edge of the row (START and
            // END): whichever side the user swipes toward reveals a trash icon
            val iconSize = (32 * density).toInt()
            val iconMarginPx = (20 * density).toInt()
            val iconStart = ImageView(requireContext()).apply {
                setImageResource(R.drawable.ic_trash)
                layoutParams = FrameLayout.LayoutParams(
                    iconSize, iconSize, Gravity.CENTER_VERTICAL or Gravity.START
                ).apply { marginStart = iconMarginPx }
            }
            val iconEnd = ImageView(requireContext()).apply {
                setImageResource(R.drawable.ic_trash)
                layoutParams = FrameLayout.LayoutParams(
                    iconSize, iconSize, Gravity.CENTER_VERTICAL or Gravity.END
                ).apply { marginEnd = iconMarginPx }
            }
            addView(iconStart)
            addView(iconEnd)
            alpha = 0f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        swipeContainer.addView(deleteBackground)

        val container = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            // The columns have a first text line of different size (18sp vs 14sp):
            // I center them vertically so the right block aligns with the left one
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 12, 16, 12)
            val itemBg = requireContext().getDrawable(R.drawable.history_item_bg)
            itemBg?.setTintList(android.content.res.ColorStateList.valueOf(
                ThemeManager.resolveThemeColor(requireContext(), R.attr.appItemBg)
            ))
            setBackground(itemBg)
            // Inside the FrameLayout: fills its width (the 8dp margin
            // between entries belongs to the swipe container)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Left column: jumps + date
        val leftColumn = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val jumpsText = TextView(requireContext()).apply {
            text = getString(R.string.history_jumps, session.jumps)
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appTextPrimary))
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
        }

        val dateText = TextView(requireContext()).apply {
            text = session.formattedDate
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appMutedText))
            textSize = 12f
        }

        leftColumn.addView(jumpsText)
        leftColumn.addView(dateText)

        // Right column: duration + speed. Fixed width (computed on the widest text
        // of all entries) and content right-aligned: the block always stays
        // at the same horizontal position in every row
        val rightColumn = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(
                rightColumnWidthPx,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Both values have the same size: if the first line of each entry
        // had a different size, the two right values would not align between entries
        val durationText = TextView(requireContext()).apply {
            text = getString(R.string.history_duration, session.formattedDuration)
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appAccent))
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
        }

        val speedText = TextView(requireContext()).apply {
            text = getString(R.string.history_speed, session.jumpsPerMinute.toInt())
            setTextColor(ThemeManager.resolveThemeColor(requireContext(), R.attr.appSuccess))
            textSize = 14f
        }

        rightColumn.addView(durationText)
        rightColumn.addView(speedText)

        container.addView(leftColumn)
        container.addView(rightColumn)

        // The entry itself goes INSIDE the swipe container, ON TOP of the
        // delete background (added first, so it sits below): dragging the
        // entry sideways reveals the red background underneath
        swipeContainer.addView(container)

        // The delete background has WRAP_CONTENT height, but the tinted
        // shape drawable has no intrinsic size: it would measure 0 and
        // collapse the whole row (the FrameLayout sizes itself on its
        // children). So the entry is measured first and the delete
        // background takes the same height. The container gets a fixed
        // width (the list's width) and WRAP_CONTENT height: if the
        // container were left to measure its width from its children, the
        // delete background (MATCH_PARENT width, 0 intrinsic) would make
        // it measure 0 as well and the rows would be invisible
        container.measure(
            View.MeasureSpec.makeMeasureSpec(listWidthPx.coerceAtLeast(1), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        deleteBackground.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            container.measuredHeight
        )

        setupSwipeToDelete(swipeContainer, container, deleteBackground, session, swipeThresholdPx)

        return swipeContainer
    }

    /**
     * Enables the horizontal swipe on a history entry: while dragging,
     * the entry slides sideways and the red delete background with the
     * trash icon becomes progressively visible; releasing past the
     * threshold deletes the session (no confirmation), otherwise the
     * entry springs back.
     */
    private fun setupSwipeToDelete(
        swipeContainer: FrameLayout,
        content: View,
        deleteBackground: View,
        session: SessionRecord,
        thresholdPx: Int
    ) {
        var downX = 0f
        var downY = 0f
        var dragging = false

        content.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    dragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging) {
                        // Start the swipe only when the gesture is clearly
                        // horizontal (never steal the vertical scroll)
                        if (abs(dx) > android.view.ViewConfiguration.get(requireContext()).scaledTouchSlop && abs(dx) > abs(dy)) {
                            dragging = true
                        } else {
                            return@setOnTouchListener true
                        }
                    }
                    // The entry slides sideways (clamped) and the delete
                    // background fades in proportionally to the distance
                    content.translationX = dx.coerceIn((-2 * thresholdPx).toFloat(), (2 * thresholdPx).toFloat())
                    deleteBackground.alpha = (abs(dx) / thresholdPx).coerceIn(0f, 1f)
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging && abs(content.translationX) >= thresholdPx
                        && event.actionMasked == MotionEvent.ACTION_UP) {
                        // Swipe past the threshold: delete without confirmation.
                        // The delete session is removed from the list while the
                        // touch listener is still handling this event, so the
                        // rebuild (removeAllViews + re-add) must happen OUTSIDE
                        // the current input pass: deferring it with post() avoids
                        // removing a view that is still in touch/transient state,
                        // which corrupted the children array and crashed the draw
                        // pass (NPE in ViewGroup.dispatchDraw)
                        content.animate().cancel()
                        deleteBackground.animate().cancel()
                        HistoryStore.deleteSession(requireContext(), session.timestamp)
                        content.post { refreshHistory() }
                    } else {
                        // Not enough (or the gesture was cancelled): spring back
                        // to the resting position
                        content.animate()
                            .translationX(0f)
                            .setDuration(150)
                            .setInterpolator(AccelerateDecelerateInterpolator())
                            .start()
                        deleteBackground.animate()
                            .alpha(0f)
                            .setDuration(150)
                            .start()
                    }
                    dragging = false
                    true
                }

                else -> false
            }
        }
    }
}