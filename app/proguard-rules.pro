# What the shrinker (R8) may not remove or change.
#
# The published build is shrunk: code nothing calls is left out and the rest is optimised. R8 can't see code that is
# found by its NAME while the app runs, so each such place has a line here that says who looks for it. After adding a
# library, look for Class.forName, getConstructor, newInstance, proxies and annotations read at run time in it.
# tools/kept.py checks a finished APK for the classes named here; tools/publish.sh runs it.

# Names stay as written: a crash report names the real class and method, and names stored or sent by one build are
# known to the next. Line numbers in one are the shrinker's own: tools/publish.sh keeps the list that turns them back
# into Strata's (maps/, not in git), for `retrace` from the Android SDK's command-line tools.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# --- Strata itself ---------------------------------------------------------------------------------------------------
# Started by name in another process: by app_process (wireless debugging) and by Shizuku.
-keep class app.strata.elevated.HelperMain { public static void main(java.lang.String[]); }
-keep class app.strata.elevated.FileHelperImpl { <init>(...); }

# --- Encryption ------------------------------------------------------------------------------------------------------
# Bouncy Castle lists its algorithms by class name, thousands of them, and Java creates them from that list.
# SSH, encrypted FTP's own certificate, APK signing keys and the wireless debugging certificate all ask by algorithm.
-keep class org.bouncycastle.jcajce.provider.** { *; }
-keep class org.bouncycastle.jce.provider.** { *; }
-keep class org.bouncycastle.pqc.jcajce.provider.dilithium.** { *; }
-keep class org.bouncycastle.pqc.jcajce.provider.falcon.** { *; }
-keep class org.bouncycastle.pqc.jcajce.provider.lms.** { *; }
-keep class org.bouncycastle.pqc.jcajce.provider.ntru.** { *; }
-dontwarn org.bouncycastle.**
# Certificate parts are found by name and made through their constructors (wireless debugging).
-keep class android.sun.security.** { *; }
-dontwarn android.sun.**
# The pairing code's native half.
-keep class io.github.muntashirakon.crypto.spake2.** { *; }

# --- Network drives and sharing ----------------------------------------------------------------------------------------
# SMB: its message bus finds the methods marked @Handler, and builds what calls them, by reflection.
-keep class net.engio.mbassy.** { *; }
-keepclassmembers class * { @net.engio.mbassy.listener.Handler <methods>; }
-dontwarn javax.el.**
# The FTP server's network layer makes one processor for each core through its constructor.
-keep class org.apache.mina.transport.socket.nio.NioProcessor { <init>(...); }
# The SFTP server: listeners are called through proxies of their interfaces; its network layer and security set-up are
# made by name through empty constructors.
-keep interface * extends org.apache.sshd.common.util.SshdEventListener { *; }
-keep class org.apache.sshd.common.util.security.** { *; }
-keep class * implements org.apache.sshd.common.io.IoServiceFactoryFactory { <init>(...); }

# --- Archives, PDFs and APKs -------------------------------------------------------------------------------------------
# Extra fields inside zips are made from their class; so are the exceptions the library throws.
-keep class * implements org.apache.commons.compress.archivers.zip.ZipExtraField { <init>(); }
-keepclassmembers class * extends java.io.IOException { <init>(java.lang.String); }
# Zstandard is looked up by name before it is used.
-keep class com.github.luben.zstd.ZstdInputStream { *; }
-keep class com.github.luben.zstd.ZstdOutputStream { *; }
# The APK signer reads and writes certificates through annotated fields.
-keep class com.android.apksig.internal.asn1.** { *; }
-keep @com.android.apksig.internal.asn1.Asn1Class class * { *; }
# JPEG 2000 pictures inside PDFs need a library Strata doesn't have; the PDF library checks for it.
-dontwarn com.gemalto.jp2.**

# --- Not on Android, and never were ------------------------------------------------------------------------------------
# Desktop Java's Kerberos sign-in and remote management, and a second Ed25519 library the SFTP server can use if present
# (Bouncy Castle does that here). The libraries mention them; none of those paths runs on a phone.
-dontwarn org.ietf.jgss.**
-dontwarn java.rmi.UnmarshalException
-dontwarn javax.management.**
-dontwarn javax.security.auth.login.**
-dontwarn net.i2p.crypto.eddsa.**
