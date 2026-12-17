# Publish Voxora to GitHub

The GitHub account connected for this project is `Drkhaste`. The repository name chosen for this project is `Drkhaste/voxora` and the repository should be **public**.

## 1. Install GitHub CLI on Debian

```bash
sudo apt update
sudo apt install gh
```

If the Debian package is not available in your configured repositories, use the official installation instructions: <https://github.com/cli/cli/blob/trunk/docs/install_linux.md>.

## 2. Authenticate

```bash
gh auth login
```

Choose GitHub.com, HTTPS, and browser authentication (or the available device-code flow).

## 3. Publish this source tree

From the project root:

```bash
chmod +x scripts/publish-to-github.sh
./scripts/publish-to-github.sh
```

The script initializes a `main` branch, creates an initial commit, creates the public `Drkhaste/voxora` repository if it does not exist, and pushes the source. It does not upload model binaries or compiled installers; GitHub Actions fetches and verifies the model assets during each build.

## 4. Check the first build

Open <https://github.com/Drkhaste/voxora/actions>. The `Build Voxora for Android, Windows and Linux` workflow should run on the first push to `main`.

Expected artifacts:

- `voxora-build-android-arm64`: installable debug APK
- `voxora-build-linux-x64`: Linux DEB installer
- `voxora-build-windows-x64`: Windows MSI and EXE installers

To publish a GitHub Release after all platform jobs pass:

```bash
git tag v0.1.0
git push origin v0.1.0
```

The workflow creates a Release and attaches the three platform installers when a `v*` tag is pushed.

## 5. License

Voxora is GPL-3.0-or-later because it bundles and links the tinyasr engine and its model files. Keep this repository public and publish all corresponding source changes with releases. See `LICENSE`, `COPYING`, and the third-party notices staged by `scripts/fetch_assets.sh`.
