# Preserve libsu RootService entrypoint and reflection targets
-keep class com.daxtune.core.root.DaxRootService { *; }
-dontwarn com.topjohnwu.superuser.**
