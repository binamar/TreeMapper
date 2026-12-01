# TreeMapper

Android app that builds a text tree map of any folder.

- Pick a folder (no extra permissions needed, uses the system folder picker)
- Shows each item as dir or file, with extension and size
- Skips heavy folders (.git, node_modules, build) and limits depth
- Optional: include the content of text/code files in the output (like a repo dump)
- Shows an estimated token count
- Copy the result or save it as a .txt file

The APK is built by GitHub Actions on every push. Download it from the Releases page.
