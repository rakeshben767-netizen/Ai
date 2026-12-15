from enum import Enum
from typing import Dict, List, Optional
from pydantic import BaseModel, Field


class JobStatus(str, Enum):
    QUEUED = "QUEUED"
    ANALYZING = "ANALYZING"
    AI_PROCESSING = "AI_PROCESSING"
    BUILDING = "BUILDING"
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"


class ChatMessage(BaseModel):
    role: str
    content: str


class ChatCompletionRequest(BaseModel):
    model: Optional[str] = None
    messages: List[ChatMessage]
    temperature: float = 0.2
    max_tokens: int = 2048
    stream: bool = False


class WebsiteAnalyzeRequest(BaseModel):
    url: str = Field(..., min_length=4, max_length=1024)


class GitHubAnalyzeRequest(BaseModel):
    repo_url: str = Field(..., min_length=10, max_length=1024)
    branch: Optional[str] = None


class ApkBuildRequest(BaseModel):
    project_name: str = Field(..., min_length=1, max_length=100)
    package_name: str = Field(..., min_length=3, max_length=128)
    files: Dict[str, str]


class JobStatusResponse(BaseModel):
    job_id: str
    status: JobStatus
    progress: int = 0
    summary: Optional[str] = None
    artifact_url: Optional[str] = None
    error: Optional[str] = None
