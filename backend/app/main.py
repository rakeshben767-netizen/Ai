import os
import uuid
from typing import Dict
from fastapi import FastAPI, File, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import StreamingResponse
from .ai_client import OpenAiCompatibleClient
from .analyzers import (
    inspect_apk_bytes,
    inspect_github_repo,
    inspect_website_url,
    run_isolated_gradle_build,
)
from .config import settings
from .models import (
    ApkBuildRequest,
    ChatCompletionRequest,
    GitHubAnalyzeRequest,
    JobStatus,
    JobStatusResponse,
    WebsiteAnalyzeRequest,
)

app = FastAPI(title=settings.app_name, version="1.0.0")
app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.allowed_origins.split(","),
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

ai_client = OpenAiCompatibleClient()
JOBS: Dict[str, JobStatusResponse] = {}


@app.get("/health")
async def health() -> Dict[str, str]:
    return {"status": "ok", "service": settings.app_name, "default_model": settings.ai_default_model}


@app.post("/v1/chat/completions")
async def proxy_chat_completions(req: ChatCompletionRequest):
    messages = [{"role": m.role, "content": m.content} for m in req.messages]
    if req.stream:
        return StreamingResponse(
            ai_client.stream_chat_completion(
                messages=messages,
                model=req.model,
                temperature=req.temperature,
                max_tokens=req.max_tokens,
            ),
            media_type="text/event-stream",
        )
    content = await ai_client.chat_completion(
        messages=messages,
        model=req.model,
        temperature=req.temperature,
        max_tokens=req.max_tokens,
    )
    return {
        "model": req.model or settings.ai_default_model,
        "choices": [{"index": 0, "message": {"role": "assistant", "content": content}}],
    }


@app.post("/v1/analyze/apk")
async def analyze_apk(file: UploadFile = File(...)):
    raw = await file.read()
    max_bytes = settings.max_upload_mb * 1024 * 1024
    if len(raw) > max_bytes:
        raise HTTPException(status_code=413, detail=f"APK exceeds {settings.max_upload_mb} MB limit")
    try:
        report = inspect_apk_bytes(raw)
        return {"status": "completed", "filename": file.filename, "report": report}
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"Invalid APK archive: {exc}") from exc


@app.post("/v1/analyze/website")
async def analyze_website(req: WebsiteAnalyzeRequest):
    try:
        report = await inspect_website_url(req.url)
        return {"status": "completed", "report": report}
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"Website inspection failed: {exc}") from exc


@app.post("/v1/analyze/github")
async def analyze_github(req: GitHubAnalyzeRequest):
    try:
        report = await inspect_github_repo(req.repo_url, req.branch)
        return {"status": "completed", "report": report}
    except Exception as exc:
        raise HTTPException(status_code=400, detail=f"GitHub inspection failed: {exc}") from exc


@app.post("/v1/build/apk", response_model=JobStatusResponse)
async def build_apk_project(req: ApkBuildRequest):
    job_id = str(uuid.uuid4())
    project_dir = os.path.join(settings.workspace_root, job_id)
    os.makedirs(project_dir, exist_ok=True)
    for rel_path, content in req.files.items():
        safe_rel = os.path.normpath(rel_path).lstrip(os.sep)
        if safe_rel.startswith(".."):
            continue
        target = os.path.join(project_dir, safe_rel)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        with open(target, "w", encoding="utf-8") as fh:
            fh.write(content)

    JOBS[job_id] = JobStatusResponse(job_id=job_id, status=JobStatus.BUILDING, progress=40)
    try:
        result = run_isolated_gradle_build(project_dir)
        if result["returncode"] == 0:
            job = JobStatusResponse(
                job_id=job_id,
                status=JobStatus.COMPLETED,
                progress=100,
                summary="Gradle assembleDebug succeeded",
            )
        else:
            job = JobStatusResponse(
                job_id=job_id,
                status=JobStatus.FAILED,
                progress=100,
                error=result["stderr_tail"],
            )
    except Exception as exc:
        job = JobStatusResponse(
            job_id=job_id,
            status=JobStatus.FAILED,
            progress=100,
            error=str(exc),
        )
    JOBS[job_id] = job
    return job


@app.get("/v1/jobs/{job_id}", response_model=JobStatusResponse)
async def get_job(job_id: str):
    if job_id not in JOBS:
        raise HTTPException(status_code=404, detail="Job not found")
    return JOBS[job_id]
