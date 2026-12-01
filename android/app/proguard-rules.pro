# Google ML Kit text recognition ships optional script recognizers that the
# Flutter plugin references but this app does not bundle. They are only used
# when a caller explicitly requests those scripts, so silence R8 for them.
-dontwarn com.google.mlkit.vision.text.chinese.**
-dontwarn com.google.mlkit.vision.text.devanagari.**
-dontwarn com.google.mlkit.vision.text.japanese.**
-dontwarn com.google.mlkit.vision.text.korean.**
