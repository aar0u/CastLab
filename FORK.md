# Fork maintenance

The original project is at https://codeberg.org/tom79/CastLab. This GitHub repository keeps its Git history but is not a GitHub fork.

Git does not copy remote configuration when cloning. After cloning this repository on another machine, add the upstream remote:

```sh
git remote add upstream https://codeberg.org/tom79/CastLab.git
git fetch upstream
```

The upstream branch is `main`. Review incoming changes with:

```sh
git log --oneline main..upstream/main
```

Merge them when ready with `git merge upstream/main`, then push your changes to `origin`.

The Build APK workflow runs on pushes to `main` and publishes a test APK in a GitHub prerelease. The generated Android project uses a debug signing key, so this APK cannot replace an official CastLab installation signed by another key.
