# JNI contract — moved

Stage 8 (user decision 31 Dec 2026): the previous in-house engine is
thrown away and must not be packaged in v0.8. The old
`NativeRuntime` JNI contract is obsolete.

The shell-to-core interface is now the ARMSX2 core contract:
see `ARMSX2-CORE-CONTRACT.md` in this directory and
`app/src/main/java/id/satirr/tekken5native/Armsx2Core.java`.
