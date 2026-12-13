package com.lightningkite.kiteui.views

import com.lightningkite.kiteui.Log
import com.lightningkite.kiteui.LogLevel
import com.lightningkite.kiteui.models.*
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlin.time.measureTime

public class KiteUiCss(
    public val dynamicCss: DynamicCss,
    public val log: Log? = Log("KiteUiCss", LogLevel.WARN)
) {

    init {
        // basis rules
        //language=CSS
        try {
            @Suppress("CssUnresolvedCustomProperty")
            dynamicCss.rule(
                """
            @media print {
                .do-not-print{
                    display: none !important;
                }
                .scroll-vertical {
                    overflow: hidden auto;
                }
                body > div {
                    height: unset;
                    max-width: 100vw;
                }
    
                body {
                    height: unset;
                    max-height: unset;
                    max-width: 100vw;
                    overflow: visible;
                }
                .kiteui-col > * {
                    flex-grow: 0 !important;
                    flex-shrink: 0 !important;
                    flex-basis: unset !important;
                }
            }
        """.trimIndent()
            )
        } catch (e: Exception) {
            Exception("Failed to add print ruleset", e).printStackTrace()
        }
        // Squircle/continuous corner shape support:
        // When corner-shape: squircle is supported, boost radius to take advantage of the
        // tighter squircle curve. Unsupported browsers keep the original radius as circular arcs.
        dynamicCss.rule(":root { --corner-shape-scale: 1; }")
        try {
            dynamicCss.rule("@supports (corner-shape: squircle) { :root:root { --corner-shape-scale: 3; } }")
        } catch (_: Exception) {
        }
        @Suppress("CssUnresolvedCustomProperty")
        dynamicCss.rule(
            """
            /*noinspection ALL*/@media {
            .kui {
                margin: 0;
                padding: 0;
                border: 0;
                font-size: 100%;
                font: inherit;
                vertical-align: baseline;
            }
            
            p.kui, h1.kui, h2.kui, h3.kui, h4.kui, h5.kui, h6.kui, .subtext {
                white-space: pre-wrap;
            }
            
            p.kui li.kui {
                margin-inline-start: 1em;
            }
            /* HTML5 display-role reset for older browsers */
            article.kui, aside.kui, details.kui, figcaption.kui, figure.kui, footer.kui, header.kui, hgroup.kui, menu.kui, nav.kui, section.kui {
                display: block;
            }

            .kui-basic-html-content b, .kui-basic-html-content strong { font-weight: bold; }
            .kui-basic-html-content i, .kui-basic-html-content em { font-style: italic; }
            .kui-basic-html-content u { text-decoration: underline; }
            .kui-basic-html-content s, .kui-basic-html-content strike { text-decoration: line-through; }
            /* The text's own theme color, not the browser's blue and visited purple; the browser's underline marks it. */
            .kui-basic-html-content a { color: inherit; }
    
            body {
                line-height: 1;
            }
    
            ol.kui, ul.kui {
                list-style: none;
            }
    
            blockquote.kui, q.kui {
                quotes: none;
            }
    
            blockquote.kui:before, blockquote.kui:after, q.kui:before, q.kui:after {
                content: '';
                content: none;
            }
    
            table.kui {
                border-collapse: collapse;
                border-spacing: 0;
            }

            .kui.icon {
                color: var(--icon-color, black);
            }

            .kui.padded:not(.swapImage) {
                padding: var(--padding, 0px);
            }

            input.kui[type="number"] {
                appearance: textfield;
            }

            input.kui::-webkit-outer-spin-button, input::-webkit-inner-spin-button {
                appearance: none;
            }

            progress.kui::-moz-progress-bar {
                height: 100%;
                background-color: currentcolor;
                border-radius: 1rem;
            }

            progress.kui::-webkit-progress-bar {
                border-radius: 100px;
            }

            progress.kui::-webkit-progress-value {
                height: 100%;
                background-color: currentcolor;
                border-radius: 1rem;
            }

            /* The linear bar's thinness cap, scoped away from the circular ring.
               Unscoped, this capped every <progress> at 4px tall - and being !important it beat the
               inline height sizeConstraints writes, so a ring asked for 4rem rendered as a 64x4
               sliver. min-height appeared to fix it only because min-height wins over max-height. */
            progress.kui:not(.kiteui-circular-progress) {
                max-height: 0.25rem !important;
            }

            progress.kui {
                background: none;
                border: medium;
                border-radius: 1rem;
                padding: 0px !important;
                /* WebKit/Safari (and older Blink) require the prefixed reset before
                   ::-webkit-progress-bar/::-webkit-progress-value custom styling applies;
                   without it they render the native bar and ignore the currentcolor fill.
                   Firefox uses ::-moz-progress-bar and honors the unprefixed property. */
                -webkit-appearance: none;
                -moz-appearance: none;
                appearance: none;
            }
            
            
            
           .kui.progress-ring {
              width: 100%;
              justify-content: space-around;
            }
            
            .kui.progress-ring-svg {
                display: block;
                margin: 10px auto;
            }


            @media (pointer: coarse) and (hover: none) {
                .touchscreenOnly {
                    visibility: visible;
                }
            }
            
            * {
                gap: var(--spacing, 0);
            }       

            .kui.touchscreenOnly {
            }
            .kui.disableContextMenu {
                -webkit-user-select: none !important;  
                -webkit-touch-callout: none !important;  
            }

            .kui.viewPager > :not(.recyclerViewCap) {
                width: var(--pager-width, 0rem);
                height: var(--pager-height, 0rem);
                scroll-snap-align: center;
                scroll-snap-stop: always;
            }

            .kui.viewPager {
                scroll-snap-type: x mandatory;
            }

            .kui.hideScrollbar {
                scrollbar-width: none;
            }
            .kui.hideScrollbar::-webkit-scrollbar {
                display: none;
            }

            .kui.suppress-overflow-anchors > * {
                overflow-anchor: none;
            }

            .kui.notransition, .kui.notransition * {
                transition: none !important;
            }

            .kui.animatingShowHide {
                overflow: hidden;
            }

            .kui {
                box-sizing: border-box;
                line-height: unset;
                --parentPadding: 0px;
                scrollbar-gutter: auto;
                flex-shrink: 0;
                max-width: calc(100%);
                max-height: calc(100%);
                min-height: 0px;
                min-width: 0px;
                padding: 0px;
                transition-timing-function: linear;
                transition-delay: 0s;
                transition-property: color, background-image, background-color, border-color, outline-color, outline-width, box-shadow, border-radius, opacity, backdrop-filter, transform;
            }
            
            .kui.transition {
                overflow: hidden;
            }

            .kui[hidden] {
                display: none !important;
            }

            @keyframes spin {
                0% {
                    transform: rotate(0deg);
                }
                100% {
                    transform: rotate(360deg);
                }
            }

            .ptr-indicator {
                height: 0;
                overflow: hidden;
                display: flex;
                justify-content: center;
                align-items: center;
                pointer-events: none;
                z-index: 10000;
                color: currentcolor;
            }

            .ptr-spinner {
                width: 28px;
                height: 28px;
                border: 3px solid currentcolor;
                border-top-color: transparent;
                border-radius: 50%;
                animation: spin 0.8s linear infinite;
                box-sizing: border-box;
            }

            .ptr-icon-circle {
                width: 48px;
                height: 48px;
                border-radius: 50%;
                background: var(--nearest-background-color, color-mix(in srgb, currentcolor 12%, transparent));
                box-shadow: 0 2px 8px rgba(0, 0, 0, 0.15);
                display: flex;
                justify-content: center;
                align-items: center;
                transition: transform 0.15s ease;
            }

            .ptr-arrow {
                width: 28px;
                height: 28px;
            }

            @keyframes flickerAnimation {
                0% {
                    opacity: 1;
                }
                50% {
                    opacity: 0.5;
                }
                100% {
                    opacity: 1;
                }
            }

            .kui::-webkit-scrollbar-corner {
                background: none;
            }

            .kui::-webkit-scrollbar-thumb {
                background: color-mix(in srgb, currentcolor 20%, transparent);
                border-radius: 4px;
            }

            .kui::-webkit-scrollbar {
                background: none;
                width: 8px;
                height: 8px;
            }

            /* Chrome ignores the ::-webkit-scrollbar rules above, and draws its arrowed scroll bar, wherever
               scrollbar-color or scrollbar-width is set, so only a browser without them gets those. */
            @supports not selector(::-webkit-scrollbar) {
                .kui {
                    scrollbar-color: rgb(153, 153, 153) rgba(0, 0, 0, 0);
                    scrollbar-width: thin;
                }
            }

            .kui.scroll-horizontal {
                overflow: auto hidden;
            }

            .kui.scroll-horizontal  * {
                max-width: unset;
            }

            .kui.scroll-vertical {
                overflow: hidden auto;
            }

            .kui.scroll-vertical  * {
                max-height: unset;
            }
            .kui.has-set-height * {
                max-height: 100%;
            }

            iframe#webpack-dev-server-client-overlay {
                display: none !important;
            }

            .kui.kiteui-separator {
                background-color: var(--separator-color, currentcolor);
                min-width: 1px;
                min-height: 1px;
            }

            .kui::placeholder {
                color: currentcolor;
                opacity: 0.3;
            }

            .kiteui-label.kiteui-label {
                display: flex;
                flex-direction: column;
                align-items: stretch;
            }

            .crowd {
                padding: 0px !important;
            }

            :checked.radio::after {
                opacity: 1;
                transform: none;
            }

            .radio::after {
                position: absolute;
                border-radius: 999px;
                content: "";
                display: block;
                width: 50%;
                height: 50%;
                top: 25%;
                left: 25%;
                background-color: currentcolor;
                opacity: 0.4;
                transform: scale(0);
                transition-property: opacity, transform;
                transition-timing-function: linear;
                transition-duration: var(--transition-duration, 0.25s);
            }

            .radio.radio.radio {
                appearance: none;
                width: 25px !important;
                height: 25px !important;
                position: relative;
                border-radius: 999px !important;
                padding: 0px !important;
                border-width: 0.1rem;
                border-style: solid;
                outline: none;
                border-color: var(--icon-color, currentcolor);
            }

            :checked.checkbox::after {
                opacity: 1;
                transform: rotate(-45deg);
            }

            .checkbox::after {
                position: absolute;
                content: "";
                display: block;
                width: 50%;
                height: 20%;
                top: 25%;
                left: 20%;
                border-color: currentcolor;
                border-left-style: solid;
                border-left-width: 0.2rem;
                border-bottom-width: 0.2rem;
                border-bottom-style: solid;
                opacity: 0.4;
                transform: rotate(-45deg) scale(0);
                transition-property: opacity, transform;
                transition-timing-function: linear;
                transition-duration: var(--transition-duration, 0.25s);
            }

            .checkbox.checkbox.checkbox:checked {
                opacity: 1;
            }

            .checkbox.checkbox.checkbox {
                appearance: none;
                width: 25px !important;
                height: 25px !important;
                position: relative;
                padding: 0px !important;
                border-width: 0.1rem;
                border-style: solid;
                border-color: var(--icon-color, currentcolor);
                border-radius: 20%;
                outline: none;
                opacity: 0.75;
            }

            .switch:checked::before {
                left: calc(1.4rem);
            }

            .switch::before {
                position: absolute;
                content: "";
                left: calc(-0.1rem);
                top: calc(-0.1rem);
                display: block;
                height: 1.6rem;
                width: 1.6rem;
                max-width: unset;
                max-height: unset;
                cursor: pointer;
                border: 1px solid rgba(100, 116, 139, 0.527);
                border-radius: 9999px !important;
                background-color: rgb(255, 255, 255);
                box-shadow: rgba(100, 116, 139, 0.327) 0px 3px 10px;
                transition: 0.3s;
            }

            .switch:checked {
                background-color: #20a020 !important;
            }

            .switch {
                position: relative;
                overflow: visible;
                padding: 0px !important;
                height: 1.5rem !important;
                width: 3rem !important;
                cursor: pointer;
                appearance: none;
                border-radius: 9999px !important;
                background-color: color-mix(in srgb, currentcolor 20%, transparent) !important;
                background-image: none !important;
                transition: 0.3s;
            }

            .clickable {
                cursor: pointer;
            }

            button.kui {
                position: relative;
            }

            button.kui.working::after {
                opacity: 0.5 !important;
                content: "";
                pointer-events: none;
                position: absolute;
                top: calc(50% - 15px);
                left: calc(50% - 15px);
                width: 20px !important;
                height: 20px !important;
                background: none !important;
                box-shadow: none !important;
                border-style: solid !important;
                border-color: currentcolor currentcolor currentcolor transparent !important;
                border-width: 6px !important;
                border-radius: 50% !important;
                transition: 0.3s;
                animation: 2s linear infinite spin !important;
            }
            
            .popover {
                transition-property: color, background-image, background-color, border-color, outline-color, outline-width, box-shadow, border-radius, opacity, backdrop-filter;
            }

            img.kui {
                overflow: hidden;
            }
            
            /* flow-root, not block: the bottom margins standing in for the gap must not collapse through an empty child or out of the column. */
            .optimized > * {
                display: flow-root;
            }
            .weakFill {
                width: 100%;
                height: 100%;
            }

            .spinner {
                display: block;
                width: 32px !important;
                height: 32px !important;
                opacity: 0.5;
                background: none !important;
                box-shadow: none !important;
                border-style: solid !important;
                border-color: currentcolor currentcolor currentcolor transparent !important;
                border-width: 5px !important;
                border-radius: 50% !important;
                animation: 2s linear infinite spin !important;
            }

            input.kui:focus:not(.transition), select.kui:focus:not(.transition), textarea.kui:focus:not(.transition) {
                outline: none;
            }

            /* Containers focused only to move a screen reader (announceAsNewScreen) must not draw
               the browser's focus ring around the whole screen. */
            .kui[tabindex="-1"]:focus {
                outline: none;
            }

            button.kui, input.kui, textarea.kui, select.kui {
                background: none;
                border-width: 0px;
                outline-width: 0px;
                font: unset;
                color: unset;
                text-align: start;
            }

            /* Safari (WebKit) renders a native-appearance <select> as an OS control and ignores
               CSS padding entirely. Resetting appearance makes it a styleable box so our themed
               --padding is honored. Removing the native appearance also drops the native chevron,
               so we redraw one with two gradients in currentColor (gradients honor currentColor,
               unlike background-image SVGs) so it always matches the themed text color.
               A theme with a solid background sets background-image: none with a more specific
               selector, hence !important. */
            select.kui {
                -webkit-appearance: none;
                -moz-appearance: none;
                appearance: none;
                background-image:
                    linear-gradient(45deg, transparent 50%, currentColor 50%),
                    linear-gradient(135deg, currentColor 50%, transparent 50%) !important;
                background-position:
                    right 0.9em top 55%,
                    right 0.5em top 55%;
                background-size: 0.4em 0.4em, 0.4em 0.4em;
                background-repeat: no-repeat;
            }

            /* Reserve room for the redrawn chevron on top of the theme's padding so long
               values never run under the arrow. */
            select.kui.padded {
                padding-right: calc(var(--padding, 0px) + 1.4em);
            }

            a.kui:visited {
                color: unset;
            }

            a.kui {
                text-decoration: none;
                color: unset;
                display: block;
            }

            body > div.kui {
                height: 100%;
                max-width: 100vw;
            }

            body {
                height: 100svh;
                max-height: 100svh;
                max-width: 100vw;
                overflow: hidden;
            }

            .noInteraction.noInteraction {
                pointer-events: none;
            }
            .noInteraction > * {
                pointer-events: auto;
            }

            video.scaleType-NoScale {
                object-fit: none;
            }

            video.scaleType-Stretch {
                object-fit: fill;
            }

            video.scaleType-Crop {
                object-fit: cover;
            }

            video.scaleType-Fit {
                object-fit: contain;
            }

            img.scaleType-NoScale {
                object-fit: none;
            }

            img.scaleType-Stretch {
                object-fit: fill;
            }

            img.scaleType-Crop {
                object-fit: cover;
            }

            img.scaleType-Fit {
                object-fit: contain;
            }
            
            .clickable.draggable {
                cursor: default;
            }
            .draggable {
                cursor: grab;
            }

            .swapImage > img {
                object-fit: contain;
                transition-duration: var(--transition-duration, 0.25s);
              position: absolute;
                width: 100%;
              height: 100%;
            }
            .swapImage {
              position: relative;
            }

            .swapImage.loading.useLoading::before {
                display: block;
                content: " ";
                width: 32px !important;
                height: 32px !important;
                position: absolute;
                left: calc(50% - 32px);
                top: calc(50% - 32px);
                opacity: 0.5 !important;
                background: none !important;
                box-shadow: none !important;
                border-style: solid !important;
                border-color: currentcolor currentcolor currentcolor transparent !important;
                border-width: 5px !important;
                border-radius: 50% !important;
                animation: 2s linear infinite spin !important;
            }

            .swapImage, .icon {
                overflow: hidden;
                line-height: 0px;
                display: block;
            }
            .icon {
                border-radius: 0px !important;
            }
            .icon.icon > svg {
                display: block;
                max-width: 100%;
                max-height: 100%;
            }
            
            .textarea-container {
              /* easy way to plop the elements on top of each other and have them both sized based on the tallest one's height */
              display: grid;
              position: relative;
              overflow-y: auto;
            }
            .textarea-container::after {
              /* Note the weird space! Needed to preventy jumpy behavior */
              content: attr(data-replicated-value) " ";

              /* This is how textarea text behaves */
              white-space: pre-wrap;

              /* Hidden from view, clicks, and screen readers */
              visibility: hidden;
              
              padding: 2px;
            }
            .textarea-container > textarea {
              /* You could leave this, but after a user resizes, then it ruins the auto sizing */
              resize: none;
              position: absolute;
              left: 0;
              right: 0;
              top: 0;
              bottom: 0;
            }
            .textarea-container > textarea,
            .textarea-container::after {
              /* Identical styling required!! */
              font: inherit;

              /* Place on top of each other */
              grid-area: 1 / 1 / 2 / 2;
            }

            .kiteui-space {
                display: block;
                min-height: calc(var(--space-multiplier, 1.0) * var(--spacing, 0px));
                min-width: calc(var(--space-multiplier, 1.0) * var(--spacing, 0px));
            }

            .kui:hover.visibleOnParentHover {
                visibility: visible;
            }

            .kui:hover > .visibleOnParentHover {
                visibility: visible;
            }

            .visibleOnParentHover {
                visibility: hidden;
                width: auto;
                height: auto;
                max-width: unset;
                max-height: unset;
            }

            }
        """.trimIndent()
        )
        for (h in Align.entries + listOf(null))
            for (v in Align.entries + listOf(null))
                dynamicCss.rule(
                    """
                    .kui.snapTo-$h-$v > :not(:first-child) {
                        scroll-snap-align: ${listOfNotNull(h, v).joinToString(" ") { it.name.lowercase() }}
                    }
                """.trimIndent()
                )
        try {
            dynamicCss.rule(
                """progress.kui::-webkit-progress-value {
                    height: 100%;
                    background-color: currentColor;
                    border-radius: 1rem;
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        try {
            dynamicCss.rule(
                """progress.kui::-webkit-progress-bar {
                    border-radius: 100px;
                    background: var(--nearest-background-color);
                    padding: 1px;
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        try {
            dynamicCss.rule(
                """progress.kui::-moz-progress-bar {
                    height: 100%;
                    background-color: currentColor;
                    border-radius: 1rem;
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        /*
         * The circular progress ring. Shares the <progress> tag with the linear bar above, so the
         * element and its parts have to be restyled here rather than left to inherit the bar rules.
         *
         * The arc is a conic-gradient swept to --kiteui-progress turns, masked down to a band so
         * the middle stays hollow. Driving it from a custom property means updating the ratio is a
         * single style write with no arc geometry recomputed in script, and it renders identically
         * from server-side HTML because the markup alone carries the value.
         */
        try {
            dynamicCss.rule(
                """progress.kui.kiteui-circular-progress {
                    --kiteui-progress: 0;
                    --kiteui-progress-width: 3px;
                    appearance: none;
                    -webkit-appearance: none;
                    border: none;
                    aspect-ratio: 1 / 1;
                    border-radius: 50%;
                    background: conic-gradient(
                        currentcolor calc(var(--kiteui-progress) * 360deg),
                        var(--nearest-background-color, transparent) 0
                    );
                    -webkit-mask: radial-gradient(
                        closest-side,
                        transparent calc(100% - var(--kiteui-progress-width)),
                        #000 calc(100% - var(--kiteui-progress-width))
                    );
                    mask: radial-gradient(
                        closest-side,
                        transparent calc(100% - var(--kiteui-progress-width)),
                        #000 calc(100% - var(--kiteui-progress-width))
                    );
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        // These must out-specify the linear bar's own progress.kui::-webkit-progress-* rules above,
        // hence naming the tag and both classes: otherwise the bar paints over the ring.
        try {
            dynamicCss.rule(
                """progress.kui.kiteui-circular-progress::-webkit-progress-bar {
                    background: transparent;
                    border-radius: 0;
                    padding: 0;
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        try {
            dynamicCss.rule(
                """progress.kui.kiteui-circular-progress::-webkit-progress-value {
                    background: transparent;
                    background-color: transparent;
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        try {
            dynamicCss.rule(
                """progress.kui.kiteui-circular-progress::-moz-progress-bar {
                    background: transparent;
                    background-color: transparent;
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        try {
            dynamicCss.rule(
                """input.kui::-webkit-outer-spin-button, input.kui::-webkit-inner-spin-button {
                    -webkit-appearance: none;
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
        try {
            dynamicCss.rule(
                """input.kui[type=number] {
                    -moz-appearance: textfield
                }"""
            )
        } catch (e: Throwable) { /*squish*/
        }
    }

    private val transitionHandled = HashSet<String>()
    public fun transition(transition: ScreenTransition): String {
        if (!transitionHandled.add(transition.name)) return "transition-${transition.name}"

        fun Transformation.toCssTransform(): String {
            val parts = mutableListOf<String>()
            if (translationX != 0.0 || translationY != 0.0) {
                parts.add("translate(${(translationX * 100).toInt()}%, ${(translationY * 100).toInt()}%)")
            }
            if (scaleX != 1.0 || scaleY != 1.0) {
                parts.add("scale($scaleX, $scaleY)")
            }
            if (rotation != 0.0) {
                parts.add("rotate(${rotation}deg)")
            }
            if (rotationX != 0.0) {
                parts.add("rotateX(${rotationX}deg)")
            }
            if (rotationY != 0.0) {
                parts.add("rotateY(${rotationY}deg)")
            }
            if (translationZ != 0.0) {
                parts.add("translateZ(${translationZ}px)")
            }
            return if (parts.isEmpty()) "none" else parts.joinToString(" ")
        }

        // Enter: from entryTransform to identity
        dynamicCss.rule(buildString {
            append("@keyframes transition-${transition.name}-enter { from { ")
            append("transform: ${transition.entryTransform.toCssTransform()}; ")
            if (transition.fade) append("opacity: 0; ")
            append("} to { ")
            append("transform: none; ")
            if (transition.fade) append("opacity: 1; ")
            append("} }")
        }, 0)
        // Exit: from identity to exitTransform
        dynamicCss.rule(buildString {
            append("@keyframes transition-${transition.name}-exit { from { ")
            append("transform: none; ")
            if (transition.fade) append("opacity: 1; ")
            append("} to { ")
            append("transform: ${transition.exitTransform.toCssTransform()}; ")
            if (transition.fade) append("opacity: 0; ")
            append("} }")
        }, 0)
        return "transition-${transition.name}"
    }

    private fun Dimension.toBoxShadow(): String {
        if (value.roughPx == 0.0)
            return "none"

        return listOf(
            "0px ${this.times(3.0 / 2).value} ${this.div(2).value} -${this.value} rgba(0, 0, 0, 0.2)",
            "0px ${this.value} ${this.value} 0px rgba(0, 0, 0, 0.14)",
            "0px ${this.div(2).value} ${this.times(5.0 / 2).value} 0px rgba(0, 0, 0, 0.12)",
        ).joinToString(", ")
    }

    private fun Duration.toCss() = this.toDouble(DurationUnit.SECONDS).toString() + "s"

    private fun BackdropFilter.toCss(): String = when (this) {
        is BackdropFilter.Blur -> "blur(${amount.value})"
    }

    private fun joinGradientStops(stops: List<GradientStop>): String {
        return stops.joinToString {
            "${it.color.toWeb()} ${it.ratio * 100}%"
        }
    }

    private var cssGenTotal: Duration = 0.seconds

    private sealed interface CollisionTracker {
        fun declare(theme: Theme)
        fun checkAndReport(theme: Theme)

        class WarnOnce(val log: Log) : CollisionTracker {
            val sources = HashMap<String, Theme>()
            val reported = HashSet<String>()

            override fun declare(theme: Theme) {
                sources[theme.id] = theme
            }

            override fun checkAndReport(theme: Theme) {
                val prior = sources[theme.id]
                if (prior != null && prior !== theme && !prior.structurallyEquals(theme) &&
                    reported.add(theme.id)
                ) {
                    log.warn(
                        "Theme id collision on '${theme.id}': two different Themes share this id, so " +
                                "both render with the CSS generated for the first one and the second one's " +
                                "differences - including any semanticOverrides - are dropped. Give the themes " +
                                "distinct ids (Theme.copy and the semantic helpers chain ids for you; " +
                                "Theme.customize and the Theme constructor do not)."
                    )
                }
            }
        }

        class CountWarnings(val log: Log) : CollisionTracker {
            val sources = HashMap<String, Pair<Theme, Int>>()

            override fun declare(theme: Theme) {
                sources[theme.id] = theme to 0
            }

            override fun checkAndReport(theme: Theme) {
                val (prior, count) = sources[theme.id] ?: return
                if (prior !== theme && !prior.structurallyEquals(theme)) {
                    if (count == 0) log.warn(
                        "Theme id collision on '${theme.id}': two different Themes share this id, so " +
                                "both render with the CSS generated for the first one and the second one's " +
                                "differences - including any semanticOverrides - are dropped. Give the themes " +
                                "distinct ids (Theme.copy and the semantic helpers chain ids for you; " +
                                "Theme.customize and the Theme constructor do not)."
                    )
                    else log.info("'${theme.id}' additional collision found (count = $count)")
                }
                sources[theme.id] = (prior to count + 1)
            }
        }

        class StacktraceOnce(val log: Log) : CollisionTracker {
            val sources = HashMap<String, Pair<Theme, Exception>>()
            val reported = HashSet<String>()

            override fun declare(theme: Theme) {
                sources[theme.id] = theme to Exception("Theme first declared here")
            }

            override fun checkAndReport(theme: Theme) {
                val (prior, declaredAt) = sources[theme.id] ?: return
                if (prior !== theme && !prior.structurallyEquals(theme) &&
                    reported.add(theme.id)
                ) {
                    log.warn(
                        "Theme id collision on '${theme.id}': two different Themes share this id, so " +
                                "both render with the CSS generated for the first one and the second one's " +
                                "differences - including any semanticOverrides - are dropped. Give the themes " +
                                "distinct ids (Theme.copy and the semantic helpers chain ids for you; " +
                                "Theme.customize and the Theme constructor do not).\n" +
                                "First declared at:\n${declaredAt.stackTraceToString()}"
                    )
                }
            }
        }
    }

    /**
     * Ids whose `t-<id>` class has already been generated. On the HTML targets a theme reaches
     * the DOM as that one class, so [Theme.id] - not the Theme object - is the rendering identity,
     * and the CSS behind an id is generated exactly once.
     */
    private val themeInteractiveHandled = HashSet<String>()

    private val collisions: CollisionTracker? = when (log?.level) {
        LogLevel.LOG -> CollisionTracker.StacktraceOnce(log)
        LogLevel.INFO -> CollisionTracker.CountWarnings(log)
        LogLevel.WARN -> CollisionTracker.WarnOnce(log)
        else -> null
    }

    public fun themeInteractive(theme: Theme): String {
        if (!themeInteractiveHandled.add(theme.id)) {
            collisions?.checkAndReport(theme)
            return theme.classes
        }
        else collisions?.declare(theme)

        measureTime {
            theme.derivedFrom?.let { themeInteractive(it) }
            theme(theme)
            val cs = theme.classSelector
            fun sub(subthemeGen: Semantic?, asSelectors: List<String>, diff: Theme = theme) {
                val subtheme = subthemeGen?.let { s -> theme[s] } ?: theme.withoutBack
                if (theme != subtheme.theme) {
                    theme(
                        subtheme.theme,
                        diff,
                        asSelectors = asSelectors.flatMap { listOf("$it $cs", "$it$cs") },
                        includeMaybeTransition = subtheme.drawBackground
                    )
                }
                val hov = subtheme[HoverSemantic]
                theme(
                    hov.theme,
                    diff,
                    asSelectors = asSelectors.flatMap {
                        listOf(
                            ".clickable:hover$it $cs",
                            ".clickable:hover$it$cs",
                        )
                    },
                    includeMaybeTransition = hov.drawBackground,
                    mediaQuery = "(hover : hover)"
                )
                val foc = subtheme[FocusSemantic]
                theme(
                    foc.theme,
                    diff,
                    asSelectors = asSelectors.flatMap {
                        listOf(
                            ".clickable:focus-visible$it $cs",
                            ".clickable:focus-visible$it$cs",
                            "input:focus$it$cs",
                            "textarea:focus$it$cs",
                            "select:focus$it$cs",
                            ".hasNoBackField:focus-within$it$cs",
                        )
                    },
                    includeMaybeTransition = foc.drawBackground
                )
                val dwn = subtheme[DownSemantic]
                theme(
                    dwn.theme,
                    diff,
                    asSelectors = asSelectors.flatMap {
                        listOf(
                            ".clickable:active$it $cs",
                            ".clickable:active$it$cs",
                        )
                    },
                    includeMaybeTransition = dwn.drawBackground
                )
                val dis = subtheme[DisabledSemantic]
                theme(
                    dis.theme,
                    diff,
                    asSelectors = asSelectors.flatMap {
                        listOf(
                            ".clickable:disabled$it $cs",
                            ".clickable:disabled$it$cs",
                        )
                    },
                    includeMaybeTransition = dis.drawBackground,
                )
                val print = subtheme[PrintSemantic]
                theme(
                    print.theme,
                    diff,
                    asSelectors = asSelectors.map { "$it$cs$cs" },
                    includeMaybeTransition = print.drawBackground,
                    mediaQuery = "print"
                )
            }
            sub(null, asSelectors = listOf(""))
            sub(
                SelectedSemantic,
                diff = theme[UnselectedSemantic].theme,
                asSelectors = listOf(".checked.checkResponsive"),
            )
            sub(
                UnselectedSemantic,
                asSelectors = listOf(".checkResponsive"),
            )
        }.also {
            cssGenTotal += it
        }
        dynamicCss.flush()
        return theme.classes
    }

    private val Theme.classes: String
        get() = "t-${id}"
    private val Theme.classSelector get() = ".$classes"
    private inline fun <T> Theme.diff(diff: Theme? = null, getter: Theme.() -> T): T? =
        getter().takeUnless { diff?.getter() == it }

    internal fun theme(
        theme: Theme,
        diff: Theme? = null,
        asSelectors: List<String> = listOf(theme.classSelector),
        includeMaybeTransition: Boolean = false,
        mediaQuery: String = "",
    ): String {
        val classes = theme.classes

        fun sel(vararg plus: String): String {
            return asSelectors.asSequence().flatMap { plus.asSequence().map { p -> "$it$p" } }.joinToString(", ")
        }

        fun addToCss(selector: String, key: String, value: String) {
            dynamicCss.add(selector, key, value, mediaQuery)
        }

        val directSel = sel(".kui")

        val backSel = (if (includeMaybeTransition) sel(".kui.clickable") else sel(".kui.transition"))
        val paddedSel = (if (includeMaybeTransition) sel(".kui.clickable") else sel(".kui.padded"))

        theme.diff(diff) { background }?.let {
            if (diff?.background is FadingColor) addToCss(backSel, "animation", "none")
            when (it) {
                is Color -> {
                    addToCss(backSel, "background-color", it.toWeb())
                    addToCss(backSel, "background-image", "none")
                }

                is FadingColor -> {
                    dynamicCss.rule(
                        """
                        @keyframes ${theme.id}-flickerAnimation {
                        0% {
                            background-color: ${it.base.toWeb()};
                        }
                        50% {
                            background-color: ${it.alternate.toWeb()};
                        }
                        100% {
                            background-color: ${it.base.toWeb()};
                        }
                    }
                    """.trimIndent()
                    )
                    addToCss(backSel, "animation", "2s infinite ${theme.id}-flickerAnimation")
                    addToCss(backSel, "background-color", it.base.toWeb())
                    addToCss(backSel, "background-image", "none")
                }

                is LinearGradient -> {
                    addToCss(backSel, "background-color", it.closestColor().toWeb())
                    addToCss(
                        backSel, "background-image", "linear-gradient(${it.angle.plus(Angle.quarterTurn).turns}turn, ${
                            joinGradientStops(it.stops)
                        })"
                    )
                    addToCss(backSel, "background-attachment", (if (it.screenStatic) "fixed" else "unset"))
                }

                is RadialGradient -> {
                    addToCss(backSel, "background-color", it.closestColor().toWeb())
                    addToCss(
                        backSel, "background-image", "radial-gradient(circle at center, ${
                            joinGradientStops(it.stops)
                        })"
                    )
                    addToCss(backSel, "background-attachment", (if (it.screenStatic) "fixed" else "unset"))
                }
            }
        }

        theme.diff(diff) { outlineWidth }?.let {
            addToCss(backSel, "outline-width", it.value.toString())
            addToCss(backSel, "outline-style", if (it != 0.px) "solid" else "none")
            // hack!  this makes button bars possible, though it does change where the outline goes.
            // TODO: please please figure out a better way
            addToCss(backSel, "outline-offset", it.times(-1).coerceAtLeast(theme.padding.top.times(-1)).value.toString())
//            addToCss(backSel, "outline-offset", it.times(-1).value.toString())
        }
        theme.diff(diff) { elevation }?.let {
            addToCss(backSel, "box-shadow", theme.elevation.toBoxShadow())
        }

        theme.diff(diff) { gap }?.let { addToCss(directSel, "--spacing", it.value.toString()) }
        theme.diff(diff) { padding }?.let { addToCss(directSel, "--padding", it.css()) }
        theme.diff(diff) { font.size }?.let { addToCss(directSel, "font-size", it.value.toString()) }
        theme.diff(diff) { font.font }?.let { addToCss(directSel, "font-family", it.let { dynamicCss.font(it) }) }
        theme.diff(diff) { font.weight }?.let { addToCss(directSel, "font-weight", it.toString()) }
        theme.diff(diff) { font.italic }
            ?.let { addToCss(directSel, "font-style", it.let { if (it) "italic" else "normal" }) }
        theme.diff(diff) { font.allCaps }
            ?.let { addToCss(directSel, "text-transform", it.let { if (it) "uppercase" else "none" }) }
        theme.diff(diff) { font.lineSpacingMultiplier }
            ?.let { addToCss(directSel, "line-height", it.toString()) }
        theme.diff(diff) {
            when {
                font.strikethrough && font.underline -> "underline line-through"
                font.strikethrough -> "line-through"
                font.underline -> "underline"
                else -> "none"
            }
        }
            ?.let { addToCss(directSel, "text-decoration-line", it) }
        theme.diff(diff) { font.lineSpacingMultiplier }?.let { addToCss(directSel, "line-height", it.toString()) }
        theme.diff(diff) { font.additionalLetterSpacing }
            ?.let {
                addToCss(directSel, "letter-spacing", it.value.toString())
            }
        theme.diff(diff) { outline }?.let { addToCss(directSel, "outline-color", it.closestColor().toWeb()) }
        theme.diff(diff) { transitionDuration }?.let { addToCss(directSel, "transition-duration", it.toCss()) }
        theme.diff(diff) { transitionDuration }?.let { addToCss(directSel, "--transition-duration", it.toCss()) }
        theme.diff(diff) { background }
            ?.let { addToCss(directSel, "--nearest-background-color", it.closestColor().toWeb()) }
        run {
            val radiiChanged = theme.diff(diff) { cornerRadii }
            val shapeChanged = theme.diff(diff) { cornerShape }
            if (radiiChanged != null || shapeChanged != null) {
                val radii = theme.cornerRadii
                if (theme.cornerShape == CornerShape.Continuous) {
                    // Use CSS variable --corner-shape-scale to boost radius when squircle is supported.
                    // Unsupported browsers get 1x radius; supported browsers get 2x + corner-shape.
                    addToCss(paddedSel, "border-radius", radii.toRawCornerRadius(scaleCssVar = "--corner-shape-scale"))
                    addToCss(paddedSel, "corner-shape", "squircle")
                } else {
                    addToCss(paddedSel, "border-radius", radii.toRawCornerRadius())
                }
            }
        }
        theme.diff(diff) { blurBackground }?.let {

            if (it.value != DimensionRaw.zero) {
                val filterValue = "blur(${it.value})"
                if (filterValue.isNotEmpty()) {
                    addToCss(backSel, "backdrop-filter", filterValue)
                    addToCss(backSel, "-webkit-backdrop-filter", filterValue)
                } else {
                    addToCss(backSel, "backdrop-filter", "none")
                    addToCss(backSel, "-webkit-backdrop-filter", "none")
                }
            } else {
                addToCss(backSel, "backdrop-filter", "none")
                addToCss(backSel, "-webkit-backdrop-filter", "none")
            }
        }
        theme.diff(diff) { foreground }?.let {
            addToCss(directSel, "color-scheme", if (it.closestColor().perceivedBrightness > 0.5) "dark" else "light")
            when (it) {
                is Color -> addToCss(directSel, "color", it.toWeb())
                is FadingColor -> addToCss(directSel, "color", it.base.toWeb())
                is LinearGradient -> {
                    addToCss(directSel, "color", "linear-gradient(${it.angle.plus(Angle.quarterTurn).turns}turn, ${joinGradientStops(it.stops)})")
                    addToCss(directSel, "background", "-webkit-linear-gradient(${it.angle.plus(Angle.quarterTurn).turns}turn, ${joinGradientStops(it.stops)})")
                    addToCss(directSel, "-webkit-background-clip", "text")
                    addToCss(directSel, "-webkit-text-fill-color", "transparent")
                }

                is RadialGradient -> {
                    addToCss(directSel, "color", "radial-gradient(circle at center, ${joinGradientStops(it.stops)})")
                    addToCss(directSel, "background", "-webkit-radial-gradient(circle at center, ${joinGradientStops(it.stops)})")
                    addToCss(directSel, "-webkit-background-clip", "text")
                    addToCss(directSel, "-webkit-text-fill-color", "transparent")
                }
            }
        }
        theme.diff(diff) { icon }?.let {
            when (it) {
                is Color -> addToCss(directSel, "--icon-color", it.toWeb())
                is FadingColor -> addToCss(directSel, "--icon-color", "")
                else -> addToCss(directSel, "--icon-color", it.closestColor().toWeb())
            }
        }
        theme.diff(diff) { separator }?.let {
            when (it) {
                is Color -> addToCss(directSel, "--separator-color", it.toWeb())
                is FadingColor -> addToCss(directSel, "--separator-color", "")
                else -> addToCss(directSel, "--separator-color", it.closestColor().toWeb())
            }
        }

        // theme.diff can't distinguish "unchanged" from "changed to null" since it flattens T?,
        // so the transform-cleared case is checked explicitly here.
        if (diff == null || diff.transform != theme.transform) {
            val it = theme.transform
            if (it != null) {
                val transformParts = mutableListOf<String>()

                // Add translation transforms.
                //
                // All three components are always written. translate3d() takes exactly three
                // arguments, so emitting only the non-zero ones produced `translate3d(10px)` for a
                // purely horizontal move - invalid, which makes the browser discard the whole
                // `transform` declaration and take the rotation and scale below down with it. That
                // is why a theme setting all three appeared to apply only one of them.
                if (it.translationX != 0.0 || it.translationY != 0.0 || it.translationZ != 0.0) {
                    transformParts.add(
                        "translate3d(${it.translationX}px, ${it.translationY}px, ${it.translationZ}px)"
                    )
                }

                // Add rotation transforms
                if (it.rotation != 0.0) {
                    transformParts.add("rotate(${it.rotation}deg)")
                }
                if (it.rotationX != 0.0) {
                    transformParts.add("rotateX(${it.rotationX}deg)")
                }
                if (it.rotationY != 0.0) {
                    transformParts.add("rotateY(${it.rotationY}deg)")
                }

                // Add scale transforms
                if (it.scaleX != 1.0 || it.scaleY != 1.0) {
                    transformParts.add("scale(${it.scaleX}, ${it.scaleY})")
                }

                if (transformParts.isNotEmpty()) {
                    addToCss(backSel, "transform", transformParts.joinToString(" "))
                }
            } else {
                addToCss(backSel, "transform", "none")
            }
        }

        return classes
    }

    internal fun Edges.css(): String = "${top.value} ${right.value} ${bottom.value} ${left.value}"

    internal val rowCollapsingToColumnHandled: MutableSet<String> = HashSet<String>()
    public fun rowCollapsingToColumn(breakpoints: List<Dimension>): String {
        val name = "rowCollapsingToColumn_${breakpoints.joinToString("_") { it.value.roughPx.roundToInt().toString() }}"
        if (rowCollapsingToColumnHandled.add(name)) {
            dynamicCss.rule(
                """
                .$name.rowCollapsing { display: flex }
            """
            )
            (-1..breakpoints.size - 1).forEach { index ->
                val mediaQuery = listOfNotNull(
                    breakpoints.getOrNull(index)?.let {
                        "(min-width: ${it.value})"
                    },
                    breakpoints.getOrNull(index + 1)?.let {
                        "(max-width: ${it.value})"
                    },
                ).joinToString(" and ")
                if (index.plus(2).rem(2) == 1) {
                    dynamicCss.rule(
                        """
                    @media $mediaQuery {
                        .$name.rowCollapsing {
                            flex-direction: column;
                        }
                        .$name.rowCollapsing > * {
                            flex-grow: 0 !important;
                            flex-shrink: 0 !important;
                            flex-basis: auto !important;
                        }
                        .$name.rowCollapsing > .hStart {
                            align-self: start;
                        }
                        .$name.rowCollapsing > .hCenter {
                            align-self: center;
                        }
                        .$name.rowCollapsing > .hStretch {
                            align-self: stretch;
                        }
                        .$name.rowCollapsing > .hEnd {
                            align-self: end;
                        }
                    }
                """.trimIndent()
                    )
                } else {
                    dynamicCss.rule(
                        """
                    @media $mediaQuery {
                        .$name.rowCollapsing {
                            flex-direction: row;
                        }
                        .$name.rowCollapsing > .vStart {
                            align-self: start;
                        }
                        .$name.rowCollapsing > .vCenter {
                            align-self: center;
                        }
                        .$name.rowCollapsing > .vStretch {
                            align-self: stretch;
                        }
                        .$name.rowCollapsing > .vEnd {
                            align-self: end;
                        }
                    }
                """.trimIndent()
                    )
                }
            }
        }
        return name
    }

    internal val querySetHandled: MutableMap<MediaQuery, String> = HashMap()
    private fun MediaQuery.render(): String = when (this) {
        // The transform is required: without it joinToString falls back to each child's toString(),
        // which emits the Kotlin data class rendering into the stylesheet and silently kills the query.
        is MediaQuery.Not -> "(not ${query.render()})"
        is MediaQuery.And -> queries.joinToString(" and ", "(", ")") { it.render() }
        is MediaQuery.Or -> queries.joinToString(" or ", "(", ")") { it.render() }
        is MediaQuery.DisplayMode -> when (value) {
            MediaQuery.DisplayMode.Option.Browser -> "(display-mode: browser)"
            MediaQuery.DisplayMode.Option.Fullscreen -> "(display-mode: fullscreen)"
            MediaQuery.DisplayMode.Option.MinimalUI -> "(display-mode: minimal-ui)"
            MediaQuery.DisplayMode.Option.PictureInPicture -> "(display-mode: picture-in-picture)"
            MediaQuery.DisplayMode.Option.Standalone -> "(display-mode: standalone)"
            MediaQuery.DisplayMode.Option.WindowControlsOverlay -> "(display-mode: window-controls-overlay)"
        }

        is MediaQuery.Hover -> when (value) {
            MediaQuery.Hover.Option.None -> "(hover: none)"
            MediaQuery.Hover.Option.Hover -> "(hover: hover)"
        }

        is MediaQuery.Pointer -> when (value) {
            MediaQuery.Pointer.Option.None -> "(pointer: none)"
            MediaQuery.Pointer.Option.Coarse -> "(pointer: coarse)"
            MediaQuery.Pointer.Option.Fine -> "(pointer: fine)"
        }

        is MediaQuery.Update -> when (value) {
            MediaQuery.Update.Option.None -> "(update: none)"
            MediaQuery.Update.Option.Slow -> "(update: slow)"
            MediaQuery.Update.Option.Fast -> "(update: fast)"
        }

        is MediaQuery.MaxAspectRatio -> "(max-aspect-ratio: $ratio)"
        is MediaQuery.MinAspectRatio -> "(min-aspect-ratio: $ratio)"
        is MediaQuery.MaxHeight -> "(max-height: ${dimension.value})"
        is MediaQuery.MaxWidth -> "(max-width: ${dimension.value})"
        is MediaQuery.MinHeight -> "(min-height: ${dimension.value})"
        is MediaQuery.MinWidth -> "(min-width: ${dimension.value})"
    }

    /**
     * A class that hides its element unless [query] matches.
     *
     * Emitted as a single negated rule rather than a base rule plus an `@media` override, for two
     * reasons that both bit the previous version:
     *
     * - [DynamicCss.rule] inserts at the *top* of the stylesheet by default, so of two rules with
     *   equal specificity the one added second ends up first and loses. The `@media` override was
     *   added second, so the base rule won and the element was never shown, whatever the viewport.
     * - Restoring a hidden element needs to know what `display` it should go back to, which varies
     *   per element (`flex` for containers, `block` for text). Negating the query means only the
     *   hidden state is ever written, so nothing has to be restored.
     *
     * `display: none` rather than `visibility`, because this modifier sits in the `shownWhen` slot:
     * a non-matching element must take no space. `visibility: collapse` computes to `hidden` on
     * anything that is not a table row or column, which reserves the full layout box.
     *
     * `!important` is load-bearing, and is why `visibility` was reached for originally: layout
     * writes `display` as an *inline* style (`display: flex` on every container), and an inline
     * declaration outranks any stylesheet selector however specific. An author `!important`
     * declaration does outrank a normal inline one, so this is the only way a class can win.
     */
    public fun querySet(query: MediaQuery): String = querySetHandled.getOrPut(query) {
        val name = "querySet_${query.render().filter { it.isLetterOrDigit() }}"
        // `not all and` rather than bare `not`: it means the same thing and parses under the
        // original media-query grammar as well as the current one.
        dynamicCss.rule("@media not all and ${query.render()} { .$name { display: none !important } }")
        name
    }
}
