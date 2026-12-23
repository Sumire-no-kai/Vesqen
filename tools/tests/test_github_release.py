import base64
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
import zipfile
from unittest.mock import patch
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import github_release as release


COMMIT = "a" * 40


def metadata():
    return {"applicationId": release.APP_ID, "versionName": "1.0.0-beta.1", "versionCode": 10,
            "sourceCommit": COMMIT, "sourceBranch": "release/1.0.0-beta.1", "unsignedApkSha256": "b" * 64}


def write_apk(path, dex=b""):
    with zipfile.ZipFile(path, "w") as package:
        package.writestr("classes.dex", b"other strings")
        package.writestr("classes2.dex", dex)
    return path


def write_signed_candidate(directory, apk_bytes=b"signed-candidate"):
    apk = directory / "Vesqen-1.0.0-beta.1.apk"
    apk.write_bytes(apk_bytes)
    data = {**metadata(), "apkSha256": release.sha256(apk), "certificateSha256": release.CERT_SHA256}
    (directory / "SHA256SUMS").write_text(f"{data['apkSha256']}  {apk.name}\n")
    (directory / "release-manifest.json").write_text(json.dumps(data))
    return data


def verify_output(args):
    """What apksigner verify prints for a minSdk 28 release APK: it checks v2 only when asked to verify for an older API."""
    older_api = "--min-sdk-version" in args and int(args[args.index("--min-sdk-version") + 1]) < 28
    return (f"Signer #1 certificate SHA-256 digest: {release.CERT_SHA256}\n"
            f"Verified using v2 scheme (APK Signature Scheme v2): {'true' if older_api else 'false'}\n"
            "Verified using v3 scheme (APK Signature Scheme v3): true\n")


def listed_release(directory, draft=True, digests=None):
    """The release as the GitHub API lists it, with the SHA-256 GitHub computed for each attachment."""
    names = ("Vesqen-1.0.0-beta.1.apk", "SHA256SUMS", "release-manifest.json")
    digests = digests or {name: f"sha256:{release.sha256(directory / name)}" for name in names}
    return {"tag_name": "v1.0.0-beta.1", "draft": draft,
            "assets": [{"name": name, "digest": digest} for name, digest in digests.items()]}


class GithubReleaseTest(unittest.TestCase):
    def test_rejects_untrusted_candidate_identity(self):
        for field, value in (("versionName", "../other"), ("versionCode", True), ("versionCode", 0),
                             ("applicationId", "com.other.app"), ("sourceCommit", "c" * 40),
                             ("sourceBranch", "untrusted"), ("unsignedApkSha256", "invalid")):
            with self.subTest(field=field):
                data = {**metadata(), field: value}
                with self.assertRaises(release.ReleaseError):
                    release.validate_metadata(data, COMMIT)

    def test_version_trigger_requires_both_fields_to_advance(self):
        old = 'versionName=1.0.0-beta.1\nversionCode=10\n'
        self.assertFalse(release.version_bumped(old, old))
        self.assertTrue(release.version_bumped(old, 'versionName=1.0.0-beta.2\nversionCode=11\n'))
        for new in ('versionName=1.0.0-beta.1\nversionCode=11\n',
                    'versionName=1.0.0-beta.2\nversionCode=10\n',
                    'versionName=1.0.0-beta.2\nversionCode=9\n'):
            with self.subTest(new=new), self.assertRaises(release.ReleaseError):
                release.version_bumped(old, new)

    def test_rejects_shell_syntax_in_version_or_commit(self):
        for value in ("1.0.0;echo leak", "1.0.0\nleak", "1.0.0-$(printenv)"):
            with self.assertRaises(release.ReleaseError):
                release.validate_metadata({**metadata(), "versionName": value}, COMMIT)
        with self.assertRaises(release.ReleaseError):
            release.validate_metadata(metadata(), "HEAD")

    def test_rejects_debug_unknown_permissions_billing_and_wrong_apk(self):
        header = "package: name='io.github.sumirenokai.vesqen' versionCode='10' versionName='1.0.0-beta.1'\n"
        for badging in (header + "application-debuggable\n",
                        header + "uses-permission: name='android.permission.READ_CONTACTS'\n",
                        header + "uses-permission-sdk-23: name='com.android.vending.BILLING'\n",
                        header.replace("versionCode='10'", "versionCode='11'")):
            with patch.object(release, "run", return_value=badging):
                with self.assertRaises(release.ReleaseError):
                    release.inspect_apk(Path("candidate.apk"), Path("tools"), metadata())
        allowed = header + "".join(f"uses-permission: name='{permission}'\n" for permission in release.GITHUB_PERMISSIONS)
        with tempfile.TemporaryDirectory() as directory, patch.object(release, "run", return_value=allowed):
            release.inspect_apk(write_apk(Path(directory) / "candidate.apk"), Path("tools"), metadata())

    def test_the_apk_must_charge_exactly_when_its_version_says_so(self):
        header = "package: name='io.github.sumirenokai.vesqen' versionCode='10' versionName='1.0.0-beta.1'\n"
        self.assertFalse(release.charges({}))
        self.assertTrue(release.charges({"premiumEnforced": "true"}))
        with self.assertRaises(release.ReleaseError):
            release.charges({"premiumEnforced": "yes"})
        with self.assertRaises(release.ReleaseError):
            release.validate_metadata({**metadata(), "premiumEnforced": "true"}, COMMIT)
        with tempfile.TemporaryDirectory() as directory, patch.object(release, "run", return_value=header):
            # Every build sends usage statistics to the same host.
            free = write_apk(Path(directory) / "free.apk", b"https://vesqen-api.sumirenokai.com/v1/usage\0")
            paid = write_apk(Path(directory) / "paid.apk", release.LICENSE_API)
            release.inspect_apk(free, Path("tools"), metadata())
            release.inspect_apk(paid, Path("tools"), {**metadata(), "premiumEnforced": True})
            for apk, charging in ((free, True), (paid, False)):
                with self.subTest(apk=apk.name), self.assertRaises(release.ReleaseError):
                    release.inspect_apk(apk, Path("tools"), {**metadata(), "premiumEnforced": charging})

    def test_paid_builds_redeem_where_activation_links_open(self):
        root = Path(__file__).resolve().parents[2]
        origin = release.LICENSE_API.rstrip(b"\0").decode()
        for path in ("app/build.gradle.kts", ".github/workflows/github-release.yml"):
            self.assertIn(origin, (root / path).read_text(encoding="utf-8"))
        self.assertIn(f'android:host="{origin.removeprefix("https://")}"',
                      (root / "app/src/github/AndroidManifest.xml").read_text(encoding="utf-8"))

    def test_allowlist_covers_every_permission_the_github_manifests_declare(self):
        # The allowlist is enforced only on the built APK during a release, so a permission added to
        # a manifest without it stopped only the release job (BLUETOOTH_CONNECT, #73). Library
        # permissions reach both flavors and are caught earlier by the Play build's merged-manifest check.
        root = Path(__file__).resolve().parents[2]
        android_name = "{http://schemas.android.com/apk/res/android}name"
        declared = {
            element.get(android_name)
            for manifest in ("app/src/main/AndroidManifest.xml", "app/src/github/AndroidManifest.xml")
            for element in ET.parse(root / manifest).getroot()
            if element.tag in ("uses-permission", "uses-permission-sdk-23")
        }
        self.assertTrue(declared)
        self.assertEqual(set(), declared - release.GITHUB_PERMISSIONS)

    def test_tool_failure_does_not_expose_credentials(self):
        result = subprocess.CompletedProcess(["apksigner"], 1, "private-key-marker", "password-marker")
        with patch.object(subprocess, "run", return_value=result):
            with self.assertRaises(release.ReleaseError) as caught:
                release.run(["apksigner", "sign"])
        self.assertNotIn("marker", str(caught.exception))
        self.assertIn("exit 1", str(caught.exception))

    def test_refuses_existing_release_and_never_uploads_over_it(self):
        with tempfile.TemporaryDirectory() as directory:
            candidate = Path(directory)
            write_signed_candidate(candidate)
            results = [json.dumps([[{"tag_name": "v1.0.0-beta.1", "draft": False}]])]
            with patch.object(release, "run", side_effect=results) as command:
                with self.assertRaises(release.ReleaseError):
                    release.draft_release(candidate, "Sumire-no-kai/Vesqen", COMMIT)
                self.assertEqual(1, command.call_count)

    def test_draft_requires_github_digests_to_match_the_signed_files(self):
        with tempfile.TemporaryDirectory() as directory:
            candidate = Path(directory)
            write_signed_candidate(candidate)
            (candidate / "release-notes.md").write_text("Notes")
            good = listed_release(candidate)
            wrong = {asset["name"]: asset["digest"] for asset in good["assets"]}
            for case, listed in (
                    ("match", good),
                    ("other APK bytes", listed_release(candidate, digests={**wrong, "Vesqen-1.0.0-beta.1.apk": "sha256:" + "0" * 64})),
                    ("not computed", listed_release(candidate, digests={**wrong, "SHA256SUMS": None})),
                    ("extra attachment", listed_release(candidate, digests={**wrong, "other.apk": "sha256:" + "0" * 64})),
                    ("missing attachment", listed_release(candidate, digests={"Vesqen-1.0.0-beta.1.apk": wrong["Vesqen-1.0.0-beta.1.apk"]}))):
                with self.subTest(case=case):
                    results = [json.dumps([[]]), "created", json.dumps([[listed]])]
                    with patch.object(release, "run", side_effect=results) as command:
                        if case == "match":
                            self.assertEqual("created", release.draft_release(candidate, "owner/repo", COMMIT))
                        else:
                            with self.assertRaises(release.ReleaseError):
                                release.draft_release(candidate, "owner/repo", COMMIT)
                        self.assertEqual(3, command.call_count)

    def test_signed_candidate_requires_matching_checksum_file(self):
        with tempfile.TemporaryDirectory() as directory:
            candidate = Path(directory)
            write_signed_candidate(candidate)
            release.signed_metadata(candidate, COMMIT)
            (candidate / "SHA256SUMS").write_text(f"{'0' * 64}  Vesqen-1.0.0-beta.1.apk\n")
            with self.assertRaises(release.ReleaseError):
                release.signed_metadata(candidate, COMMIT)

    def test_acceptance_is_bound_to_exact_signed_apk(self):
        data = {**metadata(), "apkSha256": "f" * 64, "certificateSha256": release.CERT_SHA256}
        record = {**data, "install": "passed", "sameSignerUpgrade": "passed", "dataRetention": "passed",
                  "deviceEvidence": "docs/M4_DEVICE_ACCEPTANCE.md#candidate"}
        release.validate_acceptance(record, data)
        for field, value in (("apkSha256", "e" * 64), ("sourceCommit", "d" * 40),
                             ("sameSignerUpgrade", "pending"), ("deviceEvidence", "")):
            with self.subTest(field=field), self.assertRaises(release.ReleaseError):
                release.validate_acceptance({**record, field: value}, data)

    def test_manual_candidate_cannot_reuse_published_version_code(self):
        with patch.object(release, "signed_metadata", return_value=metadata()):
            history = [[{"tag_name": "v0.9.0", "draft": False,
                         "assets": [{"name": "release-manifest.json", "id": 123}]}]]
            for code in (10, 11):
                with patch.object(release, "run", side_effect=[json.dumps(history), json.dumps({"versionCode": code})]) as command:
                    with self.assertRaises(release.ReleaseError):
                        release.draft_release(Path("candidate"), "owner/repo", COMMIT)
                    self.assertEqual(2, command.call_count)

    def test_signing_failure_cleans_key_and_keeps_secrets_out_of_other_tools(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            candidate = root / "candidate"
            candidate.mkdir()
            (candidate / "candidate.apk").write_bytes(b"unsigned-candidate")
            (candidate / "candidate.json").write_text(json.dumps({**metadata(), "unsignedApkSha256": release.sha256(candidate / "candidate.apk")}))
            key_path = None

            def command(args, *, env=None):
                nonlocal key_path
                if args[0].endswith("apksigner"):
                    key_path = Path(args[args.index("--ks") + 1])
                    self.assertTrue(key_path.exists())
                    self.assertEqual(0o600, key_path.stat().st_mode & 0o777)
                    self.assertNotIn("VESQEN_KEYSTORE_BASE64", env)
                    self.assertNotIn("secret-password-marker", args)
                    raise release.ReleaseError("apksigner failed")
                self.assertNotIn("VESQEN_KEYSTORE_PASSWORD", env)
                return ""

            with patch.dict(os.environ, {"VESQEN_KEYSTORE_BASE64": base64.b64encode(b"test-key").decode(),
                                         "VESQEN_KEYSTORE_PASSWORD": "secret-password-marker", "RUNNER_TEMP": directory}):
                with patch.object(release, "inspect_apk"), patch.object(release, "run", side_effect=command):
                    with self.assertRaises(release.ReleaseError):
                        release.sign(candidate, root / "signed", COMMIT, Path("tools"))
                self.assertNotIn("VESQEN_KEYSTORE_PASSWORD", os.environ)
                self.assertNotIn("VESQEN_KEYSTORE_BASE64", os.environ)
            self.assertIsNotNone(key_path)
            self.assertFalse(key_path.exists())
            self.assertFalse((root / "signed").exists())

    def test_publish_requires_matching_tag_and_never_rebuilds_or_uploads(self):
        reminder = "Device QA and upgrade acceptance must be recorded before publishing."
        for tag_type, target, body, github_digests_match, succeeds in (
                ("missing", COMMIT, "Accepted release notes. SHA-256: {sha}", True, True),
                ("tag", COMMIT, "Accepted release notes. SHA-256: {sha}", True, True),
                ("tag", COMMIT, "Accepted release notes. SHA-256: {sha}", False, False),
                ("tag", "d" * 40, "Accepted release notes. SHA-256: {sha}", True, False),
                ("commit", COMMIT, "Accepted release notes. SHA-256: {sha}", True, False),
                ("tag", COMMIT, "Release notes. SHA-256: {sha}\n" + reminder, True, False),
                # Pasted notes with another digest typed in are refused.
                ("tag", COMMIT, "Accepted release notes. SHA-256: " + "e" * 64, True, False)):
            with self.subTest(tag_type=tag_type, target=target, github_digests_match=github_digests_match), \
                    tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                receipt = root / "docs/releases/1.0.0-beta.1.acceptance.json"
                receipt.parent.mkdir(parents=True)
                (root / "docs/evidence.md").write_text("Device QA evidence")
                data = write_signed_candidate(root, b"accepted-apk")
                listed = listed_release(root)
                if not github_digests_match:
                    listed["assets"][0]["digest"] = "sha256:" + "0" * 64
                receipt.write_text(json.dumps({**data, "install": "passed", "sameSignerUpgrade": "passed",
                                               "dataRetention": "passed", "deviceEvidence": "docs/evidence.md"}))
                commands = []

                def command(args, **kwargs):
                    commands.append(args)
                    if "verify" in args:
                        return verify_output(args)
                    if "view" in args:
                        return json.dumps({"isDraft": True, "targetCommitish": COMMIT,
                                           "body": body.replace("{sha}", data["apkSha256"])})
                    if "api" in args:
                        if "--paginate" in args:
                            return json.dumps([[listed]])
                        if "POST" in args:
                            payload = json.loads(kwargs["input_text"])
                            if args[args.index("POST") + 1].endswith("/git/tags"):
                                self.assertEqual(COMMIT, payload["object"])
                                return json.dumps({"sha": "f" * 40})
                            self.assertEqual("refs/tags/v1.0.0-beta.1", payload["ref"])
                            return "{}"
                        return json.dumps({"object": {"type": "commit", "sha": target}})
                    return ""

                ref = subprocess.CompletedProcess([], 0, json.dumps({"object": {"type": tag_type, "sha": "f" * 40}}), "")
                if tag_type == "missing":
                    ref = subprocess.CompletedProcess([], 1, "", "gh: Not Found (HTTP 404)")
                with patch.object(release, "inspect_apk"), patch.object(release, "run", side_effect=command), \
                        patch.object(subprocess, "run", return_value=ref) as tag_query:
                    if succeeds:
                        release.publish_release(root, "owner/repo", COMMIT, receipt, Path("tools"))
                    else:
                        with self.assertRaises(release.ReleaseError):
                            release.publish_release(root, "owner/repo", COMMIT, receipt, Path("tools"))
                    if reminder in body:
                        tag_query.assert_not_called()
                self.assertEqual(succeeds, any("--draft=false" in args for args in commands))
                self.assertFalse(any("upload" in args or "sign" in args or "gradlew" in args for args in commands))

    def test_published_version_guard_rejects_an_old_pending_draft(self):
        releases = [[{"draft": True, "assets": []},
                     {"draft": False, "assets": [{"name": "release-manifest.json", "id": 123}]}]]
        with patch.object(release, "run", return_value=json.dumps({"versionCode": 11})):
            with self.assertRaises(release.ReleaseError):
                release.check_published_version_codes("owner/repo", metadata(), releases)
            release.check_published_version_codes("owner/repo", {**metadata(), "versionCode": 12}, releases)

    def test_unfinished_note_placeholders_block_publication(self):
        for placeholder in ("SHA-256: `(发布时填写)`", "已通过。（发布时按 #51 蓝牙断连的结果补上）",
                            "all passed. (发布时按 #51 蓝牙断连的结果补上)", "(按 #42 的结果更新)",
                            "（按#51 的结果）", "（按 ＃51 的结果）", "（发布前填写）", "【发布时填写】", "(TBD)",
                            "Device QA and upgrade acceptance must be recorded before publishing."):
            with self.subTest(placeholder=placeholder):
                self.assertIsNotNone(release.UNFINISHED_NOTES.search(placeholder))
        for finished in ("Vesqen 1.0 needs Android 9.0 (API 28).", "发布时会自动换成 SHA-256。",
                         "Bluetooth disconnects passed (#51).", "设置里的“检查更新”（按钮）"):
            with self.subTest(finished=finished):
                self.assertIsNone(release.UNFINISHED_NOTES.search(finished))

    def test_prepare_stops_on_any_placeholder_but_the_digest(self):
        self.assertEqual([], release.unfinished_notes("SHA-256: `(发布时填写)`", digest_pending=True))
        self.assertNotEqual([], release.unfinished_notes("SHA-256: `(发布时填写)`"))
        self.assertNotEqual([], release.unfinished_notes("passed. (发布时按 #51 的结果补上)", digest_pending=True))

    def test_local_signing_exports_ledger_and_public_notes_without_ci_environment(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            candidate = root / "candidate"
            candidate.mkdir()
            apk = candidate / "candidate.apk"
            apk.write_bytes(b"unsigned-test-apk")
            data = {**metadata(), "unsignedApkSha256": release.sha256(apk)}
            (candidate / "candidate.json").write_text(json.dumps(data))
            (candidate / "release-notes.md").write_text("APK SHA-256: (发布时填写)", encoding="utf-8")

            def command(args, **kwargs):
                if "--out" in args:
                    Path(args[args.index("--out") + 1]).write_bytes(b"signed-test-apk")
                if "verify" in args:
                    return verify_output(args)
                return ""

            with patch.dict(os.environ, {"VESQEN_KEYSTORE_BASE64": base64.b64encode(b"test-key").decode(),
                                         "VESQEN_KEYSTORE_PASSWORD": "test-password", "RUNNER_TEMP": directory}, clear=True):
                with patch.object(release, "inspect_apk"), patch.object(release, "run", side_effect=command):
                    release.sign(candidate, root / "signed", COMMIT, Path("tools"))
            result = release.signed_metadata(root / "signed", COMMIT)
            self.assertEqual("", result["workflowCommit"])
            self.assertEqual("", result["workflowRun"])
            self.assertEqual(f"{result['apkSha256']}  Vesqen-1.0.0-beta.1.apk\n",
                             (root / "signed/SHA256SUMS").read_text())
            notes = (root / "signed/release-notes.md").read_text()
            self.assertIn(result["apkSha256"], notes)
            self.assertIn(COMMIT, notes)
            self.assertNotIn("must be recorded before publishing", notes)
            self.assertNotIn("Build and signing run:", notes)
            published = [[{"draft": False, "assets": [{"name": "release-manifest.json", "id": 123}]}]]
            with patch.object(release, "run", return_value=json.dumps(result)):
                release.check_published_version_codes("owner/repo", {**data, "versionCode": 11}, published)

    def test_missing_or_duplicate_published_ledger_remains_blocking(self):
        asset = {"name": "release-manifest.json", "id": 123}
        for assets in ([], [asset, asset]):
            with self.subTest(assets=assets), patch.object(release, "run") as command:
                with self.assertRaises(release.ReleaseError):
                    release.check_published_version_codes("owner/repo", metadata(), [[{"draft": False, "assets": assets}]])
                command.assert_not_called()


if __name__ == "__main__":
    unittest.main()
