from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    app_name: str = "REX AI Backend"
    environment: str = "production"
    api_host: str = "0.0.0.0"
    api_port: int = 8000

    # Independent OpenAI-compatible AI inference server (vLLM / llama.cpp)
    ai_base_url: str = "http://vllm:8000/v1"
    ai_api_key: str = "changeme-internal-token"
    ai_default_model: str = "Qwen/Qwen2.5-Coder-32B-Instruct"
    ai_vision_model: str = "Qwen/Qwen2-VL-7B-Instruct"

    # Infrastructure connections
    database_url: str = "postgresql://rexai:rexai@postgres:5432/rexai"
    redis_url: str = "redis://redis:6379/0"

    # Storage & Security
    workspace_root: str = "/var/rexai/workspaces"
    max_upload_mb: int = 100
    allowed_origins: str = "*"

    class Config:
        env_file = ".env"
        env_prefix = "REX_"


settings = Settings()
