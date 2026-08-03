-dontwarn org.commonmark.ext.gfm.strikethrough.Strikethrough

# Kiosk: SystemProperties is read reflectively, and fragments are instantiated by name
-keep class org.jellyfin.androidtv.provisioning.SystemProperties { *; }
-keep class org.jellyfin.androidtv.ui.kiosk.SimpleLiveTvFragment { *; }
