"""运维命令，在容器内通过 `docker compose exec app python -m app.manage ...` 执行。

子命令：
  reset-password [新密码] [--username 用户名]   重置登录密码并踢掉全部会话
  list-banned                                    查看 IP 黑名单
  unblock-ip <IP> | --all                        解封 IP
"""

from __future__ import annotations

import argparse
import getpass
import sys

from sqlalchemy import delete

from .db import SessionLocal, init_db
from .models import IpBlacklist, Session as DbSession, User
from .security import hash_password
from .services.login_guard import unblacklist_ip
from .timeutil import now_local


def _reset_password(args: argparse.Namespace) -> int:
    db = SessionLocal()
    try:
        user = None
        if args.username:
            user = db.query(User).filter(User.username == args.username).first()
        else:
            user = db.query(User).order_by(User.id.asc()).first()
        if not user:
            print(f"未找到用户：{args.username or '(任意)'}", file=sys.stderr)
            return 1
        password = args.password
        if not password:
            password = getpass.getpass("请输入新密码（至少 8 位）：")
            confirm = getpass.getpass("请再输入一次：")
            if password != confirm:
                print("两次输入不一致", file=sys.stderr)
                return 1
        if len(password) < 8:
            print("密码至少 8 位", file=sys.stderr)
            return 1
        user.password_hash = hash_password(password)
        user.updated_at = now_local()
        db.execute(delete(DbSession).where(DbSession.user_id == user.id))
        db.commit()
        print(f"已重置用户 {user.username} 的密码，并清空全部登录会话。")
        return 0
    finally:
        db.close()


def _list_banned(_args: argparse.Namespace) -> int:
    db = SessionLocal()
    try:
        rows = db.query(IpBlacklist).order_by(IpBlacklist.created_at.desc()).all()
        if not rows:
            print("IP 黑名单为空。")
            return 0
        for row in rows:
            expire = row.expires_at.isoformat(timespec="seconds") if row.expires_at else "永久"
            print(f"{row.ip}\t{row.created_at.isoformat(timespec='seconds')}\t到期：{expire}\t原因：{row.reason}")
        return 0
    finally:
        db.close()


def _unblock_ip(args: argparse.Namespace) -> int:
    db = SessionLocal()
    try:
        if args.all:
            count = db.query(IpBlacklist).delete()
            db.commit()
            print(f"已清空 IP 黑名单（{count} 条）。")
            return 0
        if not args.ip:
            print("请提供 IP，或使用 --all 清空黑名单", file=sys.stderr)
            return 1
        if unblacklist_ip(db, args.ip.strip()):
            print(f"已解封 {args.ip.strip()}。")
            return 0
        print(f"{args.ip.strip()} 不在黑名单中。")
        return 0
    finally:
        db.close()


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(prog="python -m app.manage", description="life-timeline 运维命令")
    sub = parser.add_subparsers(dest="command", required=True)

    p_pw = sub.add_parser("reset-password", help="重置登录密码并踢掉全部会话")
    p_pw.add_argument("password", nargs="?", help="新密码（不填则交互输入）")
    p_pw.add_argument("--username", default=None, help="用户名，默认第一个账号")
    p_pw.set_defaults(func=_reset_password)

    p_list = sub.add_parser("list-banned", help="查看 IP 黑名单")
    p_list.set_defaults(func=_list_banned)

    p_unblock = sub.add_parser("unblock-ip", help="解封 IP")
    p_unblock.add_argument("ip", nargs="?")
    p_unblock.add_argument("--all", action="store_true", help="清空整个黑名单")
    p_unblock.set_defaults(func=_unblock_ip)

    args = parser.parse_args(argv)
    init_db()
    return int(args.func(args) or 0)


if __name__ == "__main__":
    raise SystemExit(main())
