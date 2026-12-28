package org.chromium.chrome.browser.verve.update

import androidx.core.content.FileProvider

/** Dedicated FileProvider so Verve's authority never collides with Chromium's. */
class VerveUpdateFileProvider : FileProvider()