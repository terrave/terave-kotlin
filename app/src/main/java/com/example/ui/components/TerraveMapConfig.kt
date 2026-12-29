package com.example.ui.components

import android.content.Context
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.MapTileIndex
import java.io.File

/**
 * Configures osmdroid with a persistent offline tile cache (300 MB) and
 * real Esri World Imagery satellite tiles (z/y/x) + OpenStreetMap street tiles.
 * Requires zero API keys and serves cached tiles seamlessly offline.
 */
object TerraveMapConfig {
    private var initialized = false

    val EsriSatelliteTileSource: OnlineTileSourceBase = object : XYTileSource(
        "EsriWorldImagery",
        0,
        19,
        256,
        ".jpg",
        arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/"),
        "Tiles © Esri — Source: Esri, Maxar, Earthstar Geographics"
    ) {
        override fun getTileURLString(pMapTileIndex: Long): String {
            val z = MapTileIndex.getZoom(pMapTileIndex)
            val x = MapTileIndex.getX(pMapTileIndex)
            val y = MapTileIndex.getY(pMapTileIndex)
            // Esri REST tile endpoint expects /{z}/{y}/{x}
            return "$baseUrl$z/$y/$x"
        }
    }

    val StreetTileSource: OnlineTileSourceBase = TileSourceFactory.MAPNIK

    fun ensureInitialized(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        val baseDir = File(appCtx.filesDir, "osmdroid").apply { mkdirs() }
        val cacheDir = File(baseDir, "tiles").apply { mkdirs() }
        Configuration.getInstance().apply {
            userAgentValue = "${appCtx.packageName}/1.0"
            osmdroidBasePath = baseDir
            osmdroidTileCache = cacheDir
            tileFileSystemCacheMaxBytes = 300L * 1024L * 1024L
            tileFileSystemCacheTrimBytes = 250L * 1024L * 1024L
            expirationOverrideDuration = 30L * 24L * 60L * 60L * 1000L // keep offline tiles 30 days
        }
        initialized = true
    }
}
