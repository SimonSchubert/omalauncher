package dev.omalauncher.pp.ui

private const val BAG =
    """<path fill="currentColor" fill-rule="evenodd" d="M17 17v-2a7 7 0 0 1 14 0v2h-3v-2a4 4 0 0 0-8 0v2zM12.2 17h23.6a2.2 2.2 0 0 1 2.2 2l1.5 19.6a3.2 3.2 0 0 1-3.2 3.4H11.7a3.2 3.2 0 0 1-3.2-3.4L10 19a2.2 2.2 0 0 1 2.2-2zM24 23.5q1.1 5.4 6.5 6.5q-5.4 1.1-6.5 6.5q-1.1-5.4-6.5-6.5q5.4-1.1 6.5-6.5z"/>"""

internal const val STORE_BAG_SVG = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="5 6 38 38">$BAG</svg>"""

internal fun storeSvg(plate: Int) =
    """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 52 52"><rect width="52" height="52" rx="12" fill="#%06x"/><g transform="translate(9 9) scale(0.8947) translate(-5 -6)">$BAG</g></svg>"""
        .format(plate and 0xffffff)
