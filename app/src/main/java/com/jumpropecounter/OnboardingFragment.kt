package com.jumpropecounter

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/**
 * First-launch onboarding, shown as a popup that fills almost the whole page.
 *
 * The pages live in the [pages] list: to add more pages, append entries
 * (title + body string resource ids, optional illustration) and add the
 * strings to every language folder. Pages are swiped with the finger
 * (ViewPager2 drag) or with the Next button; the dots below the card show
 * the current position. "Skip" marks the onboarding as completed and opens
 * the main page immediately.
 */
class OnboardingFragment : Fragment() {

    /** One onboarding page: a title, a body text and an optional illustration. */
    private data class Page(val titleRes: Int, val textRes: Int, val imageRes: Int = 0)

    /** The list of onboarding pages, in order. Add here to extend the flow. */
    private val pages: List<Page> = listOf(
        Page(R.string.welcome_title, R.string.welcome_text),
        Page(R.string.welcome_title_distance, R.string.welcome_text_distance, R.drawable.stickman),
    )

    private lateinit var pager: ViewPager2
    private lateinit var skipButton: Button
    private lateinit var nextButton: Button
    private lateinit var dotsContainer: LinearLayout

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        return inflater.inflate(R.layout.fragment_onboarding, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        pager = view.findViewById(R.id.welcome_pager)
        skipButton = view.findViewById(R.id.welcome_skip_button)
        nextButton = view.findViewById(R.id.welcome_next_button)
        dotsContainer = view.findViewById(R.id.welcome_page_indicator)

        pager.adapter = object : RecyclerView.Adapter<PageViewHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageViewHolder =
                PageViewHolder(
                    LayoutInflater.from(parent.context)
                        .inflate(R.layout.view_onboarding_page, parent, false)
                )

            override fun onBindViewHolder(holder: PageViewHolder, position: Int) {
                val page = pages[position]
                holder.itemView.findViewById<TextView>(R.id.welcome_page_title).setText(page.titleRes)
                holder.itemView.findViewById<TextView>(R.id.welcome_page_text).setText(page.textRes)
                val image = holder.itemView.findViewById<ImageView>(R.id.welcome_page_image)
                if (page.imageRes != 0) {
                    image.setImageResource(page.imageRes)
                    image.visibility = View.VISIBLE
                    tintStickman(image)
                } else {
                    image.visibility = View.GONE
                }
            }

            override fun getItemCount(): Int = pages.size
        }

        buildDots()

        // Keep buttons and dots in sync when the user swipes with the finger
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                updateUi(position)
            }
        })

        skipButton.setOnClickListener { finishOnboarding() }
        nextButton.setOnClickListener {
            if (pager.currentItem < pages.lastIndex) {
                pager.currentItem = pager.currentItem + 1
            } else {
                finishOnboarding()
            }
        }

        updateUi(0)
    }

    /** Creates one dot per page (called once, at startup). */
    private fun buildDots() {
        dotsContainer.removeAllViews()
        val dotSize = (resources.displayMetrics.density * 8).toInt()
        val gap = (resources.displayMetrics.density * 6).toInt()
        for (i in pages.indices) {
            val dot = View(requireContext()).apply {
                layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    if (i > 0) marginStart = gap
                }
            }
            dotsContainer.addView(dot)
        }
    }

    /** Syncs the Next button label and the dots with the current page. */
    private fun updateUi(position: Int) {
        val active = ThemeManager.resolveThemeColor(requireContext(), R.attr.appAccent)
        val inactive = ThemeManager.resolveThemeColor(requireContext(), R.attr.appTextSecondary)

        for (i in 0 until dotsContainer.childCount) {
            val dot = dotsContainer.getChildAt(i)
            val color = if (i == position) active else inactive
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
            }
        }

        nextButton.setText(
            if (position < pages.lastIndex) R.string.welcome_next else R.string.welcome_get_started
        )
    }

    /** Minimal RecyclerView ViewHolder for the onboarding pages. */
    private class PageViewHolder(view: View) : RecyclerView.ViewHolder(view)

    /**
     * The stickman illustration is black on a transparent background, so it
     * must contrast with the card: white on dark themes, black on light ones.
     * The decision is based on the resolved theme (system/dark/light), not on
     * the raw system setting, so it matches what the user actually sees.
     */
    private fun tintStickman(image: ImageView) {
        val color = when (ThemeManager.getTheme(requireContext())) {
            ThemeManager.LIGHT -> android.graphics.Color.BLACK
            ThemeManager.DARK -> android.graphics.Color.WHITE
            else -> {
                // Bright primary text means a dark background (and vice versa)
                val isDark = ThemeManager.resolveThemeColor(requireContext(), R.attr.appTextPrimary)
                    .let { (android.graphics.Color.red(it) + android.graphics.Color.green(it) + android.graphics.Color.blue(it)) >= 384 }
                if (isDark) android.graphics.Color.WHITE else android.graphics.Color.BLACK
            }
        }
        image.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
    }

    /** Marks the onboarding as completed and opens the main page. */
    private fun finishOnboarding() {
        OnboardingManager.markShown(requireContext())
        val activity = activity as? MainActivity ?: return
        activity.openMain()
        activity.requestMicPermission()
    }
}