# Pull requests

- Base branch is `main` unless the user names another one (`Base branch: …` wins).
- Run `git fetch origin` before diffing; use `git diff origin/<base>...HEAD`.
- Pass `--draft` when the user asks for a draft PR.
- Description: link the GitHub issue of the spec (e.g. `Closes #20`) and list which `T` tasks of the
  spec the PR completes. If there is no issue, ask; the user may answer `IGNORE`.
- Update `specs/status.json` and regenerate `specs/index.html` (`python3 specs/build_index.py`) when a
  PR finishes spec tasks.
