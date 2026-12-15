import io
import os
import re
import subprocess
import tempfile
import zipfile
from typing import Any, Dict, List
import httpx
from bs4 import BeautifulSoup


def inspect_apk_bytes(apk_bytes: bytes) -> Dict[str, Any]:
    """Inspect an authorized APK archive using ZIP & Androguard when available."""
    with zipfile.ZipFile(io.BytesIO(apk_bytes), "r") as zf:
        names = zf.namelist()
        dex_files = [n for n in names if n.startswith("classes") and n.endswith(".dex")]
        native_libs = sorted({n.split("/")[1] for n in names if n.startswith("lib/") and len(n.split("/")) > 2})
        layouts = [n for n in names if n.startswith("res/layout")]
        has_manifest = "AndroidManifest.xml" in names

    report: Dict[str, Any] = {
        "valid_zip": True,
        "has_manifest": has_manifest,
        "total_entries": len(names),
        "dex_files": dex_files,
        "native_abis": native_libs,
        "layout_count": len(layouts),
        "sample_layouts": layouts[:25],
    }

    try:
        from androguard.core.apk import APK  # type: ignore

        with tempfile.NamedTemporaryFile(suffix=".apk", delete=True) as tmp:
            tmp.write(apk_bytes)
            tmp.flush()
            apk = APK(tmp.name)
            report.update(
                {
                    "package_name": apk.get_package(),
                    "version_name": apk.get_androidversion_name(),
                    "version_code": apk.get_androidversion_code(),
                    "min_sdk": apk.get_min_sdk_version(),
                    "target_sdk": apk.get_target_sdk_version(),
                    "permissions": apk.get_permissions(),
                    "activities": apk.get_activities()[:40],
                    "services": apk.get_services()[:25],
                    "receivers": apk.get_receivers()[:25],
                }
            )
    except Exception as exc:
        report["androguard_note"] = f"Fallback ZIP inspection only: {exc}"

    return report


async def inspect_website_url(url: str) -> Dict[str, Any]:
    async with httpx.AsyncClient(timeout=20.0, follow_redirects=True) as client:
        resp = await client.get(url, headers={"User-Agent": "REX-AI-Inspector/1.0"})
        resp.raise_for_status()
        html = resp.text

    soup = BeautifulSoup(html, "html.parser")
    title = soup.title.string.strip() if soup.title and soup.title.string else ""
    scripts = [s.get("src") for s in soup.find_all("script") if s.get("src")]
    stylesheets = [l.get("href") for l in soup.find_all("link", rel="stylesheet") if l.get("href")]
    api_refs = sorted(set(re.findall(r"https?://[^\s\"'<>]+/api[^\s\"'<>]*", html)))[:25]

    frameworks: List[str] = []
    lower_html = html.lower()
    if "__next" in lower_html or "next.js" in lower_html:
        frameworks.append("Next.js")
    if "react" in lower_html:
        frameworks.append("React")
    if "vue" in lower_html:
        frameworks.append("Vue")
    if "tailwind" in lower_html:
        frameworks.append("Tailwind CSS")

    return {
        "final_url": str(resp.url),
        "status_code": resp.status_code,
        "title": title,
        "frameworks": frameworks,
        "script_count": len(scripts),
        "stylesheet_count": len(stylesheets),
        "scripts": scripts[:25],
        "stylesheets": stylesheets[:25],
        "api_references": api_refs,
    }


async def inspect_github_repo(repo_url: str, branch: str | None = None) -> Dict[str, Any]:
    match = re.match(r"https?://github\.com/([^/]+)/([^/#?]+)", repo_url.strip())
    if not match:
        raise ValueError("Invalid GitHub repository URL")
    owner, repo = match.group(1), match.group(2).removesuffix(".git")
    async with httpx.AsyncClient(timeout=20.0) as client:
        repo_resp = await client.get(f"https://api.github.com/repos/{owner}/{repo}")
        repo_resp.raise_for_status()
        meta = repo_resp.json()
        target_branch = branch or meta.get("default_branch", "main")
        tree_resp = await client.get(
            f"https://api.github.com/repos/{owner}/{repo}/git/trees/{target_branch}?recursive=1"
        )
        tree_resp.raise_for_status()
        tree = tree_resp.json().get("tree", [])

    paths = [item["path"] for item in tree if item.get("type") == "blob"]
    return {
        "owner": owner,
        "repo": repo,
        "default_branch": target_branch,
        "language": meta.get("language"),
        "description": meta.get("description"),
        "stars": meta.get("stargazers_count", 0),
        "file_count": len(paths),
        "sample_paths": paths[:100],
    }


def run_isolated_gradle_build(project_dir: str) -> Dict[str, Any]:
    """Run an isolated Gradle debug APK build inside the worker container."""
    gradlew = os.path.join(project_dir, "gradlew")
    cmd = [gradlew if os.path.exists(gradlew) else "gradle", "assembleDebug", "--no-daemon"]
    proc = subprocess.run(cmd, cwd=project_dir, capture_output=True, text=True, timeout=600)
    return {
        "returncode": proc.returncode,
        "stdout_tail": proc.stdout[-4000:],
        "stderr_tail": proc.stderr[-4000:],
    }
