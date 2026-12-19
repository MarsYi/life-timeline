import os
from functools import lru_cache
from pathlib import Path

from pydantic_settings import BaseSettings, SettingsConfigDict
from sqlalchemy.engine import URL


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_name: str = "life-timeline"
    app_username: str = "admin"
    app_password: str = ""
    app_port: int = 9080

    database_url_override: str = ""
    mysql_host: str = "127.0.0.1"
    mysql_port: int = 3306
    mysql_user: str = "life_timeline"
    mysql_password: str = ""
    mysql_database: str = "life_timeline"

    upload_dir: str = str(Path(__file__).resolve().parent.parent / "data" / "uploads")
    static_dir: str = ""
    public_url: str = ""
    timezone: str = "Asia/Shanghai"
    cookie_secure: bool = False
    session_days: int = 30
    scheduler_enabled: bool = True
    login_max_failures: int = 5
    login_window_seconds: int = 600
    # 可信反向代理：只有来自这些地址的请求才会读取 X-Forwarded-For 作为真实客户端 IP
    trusted_proxies: str = "127.0.0.1,::1,172.16.0.0/12,10.0.0.0/8,192.168.0.0/16"
    cors_origins: str = ""
    # 是否开放 /docs 与 /openapi.json（默认关闭，避免暴露接口文档）
    enable_docs: bool = False
    # 附件回收站：进入回收站后保留天数、最多保留张数（超出自动清掉最早进入的）
    trash_retention_days: int = 30
    trash_max_items: int = 100

    @property
    def database_url(self):
        override = self.database_url_override or os.getenv("DATABASE_URL", "")
        if override:
            return override
        return URL.create(
            "mysql+pymysql",
            username=self.mysql_user,
            password=self.mysql_password or None,
            host=self.mysql_host,
            port=self.mysql_port,
            database=self.mysql_database,
            query={"charset": "utf8mb4"},
        )

    @property
    def is_mysql(self) -> bool:
        return str(self.database_url).startswith("mysql")

    @property
    def upload_path(self) -> Path:
        return Path(self.upload_dir).resolve()

    @property
    def static_path(self) -> Path | None:
        if self.static_dir:
            return Path(self.static_dir).resolve()
        candidates = [
            Path(__file__).resolve().parent.parent / "static",
            Path(__file__).resolve().parents[2] / "frontend" / "dist",
        ]
        for path in candidates:
            if path.exists():
                return path
        return None

    @property
    def timezone_name(self) -> str:
        return self.timezone or "Asia/Shanghai"


@lru_cache
def get_settings() -> Settings:
    return Settings()


settings = get_settings()
