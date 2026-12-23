# The Godot engine calls into these from native code and finds plugin methods by reflection.
-keep class org.godotengine.godot.** { *; }
-keep class app.zuri.android.feature.town.ZuriTownPlugin { *; }
