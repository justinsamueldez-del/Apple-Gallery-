GLASS GALLERY - build the APK in the cloud (no Android Studio needed)

1. Make a free account at github.com.
2. Click "+" (top right) > New repository. Name it GlassGallery. Public or Private both work. Create it.
3. On the new repo page click "uploading an existing file".
4. Drag ALL of these from this folder into the page:
      app   (folder)
      .github   (folder; if your computer hides it, see step 6)
      build.gradle.kts
      settings.gradle.kts
      gradle.properties
   Click "Commit changes".
5. Open the "Actions" tab. A run called "Build APK" starts by itself (about 5-10 minutes).
   If nothing starts: Actions > Build APK > Run workflow.
6. If the .github folder did not upload: on the repo page click Add file > Create new file,
   type  .github/workflows/build-apk.yml  as the name, paste the contents of that file, commit.
7. When the run shows a green tick, open it and download "GlassGallery-APK" at the bottom
   (Artifacts). Unzip it to get app-debug.apk and install it on your phone.
8. If the run shows a red cross, open it, copy the red error lines and send them to Claude.
