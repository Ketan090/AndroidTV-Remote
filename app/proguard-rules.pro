# Keep line numbers useful for debugging protocol issues without leaking
# sensitive data. The protocol layer never logs keys, pairing secrets or text.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
