#!/usr/bin/env python3
"""Initialize server-only secrets and render the IP-based Nginx configuration."""
import argparse
import ipaddress
import json
import os
from pathlib import Path
import secrets
import tempfile


def private_write(path, content):
    descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    with os.fdopen(descriptor, "w") as output:
        output.write(content)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, required=True)
    parser.add_argument("--ip", required=True)
    parser.add_argument("--release", required=True)
    parser.add_argument("--finalize", action="store_true")
    args = parser.parse_args()
    ipaddress.ip_address(args.ip)
    if not args.release.isalnum():
        raise SystemExit("Release tag must contain only letters and digits")
    args.root.mkdir(parents=True, exist_ok=True)
    os.chmod(args.root, 0o700)
    env_path = args.root / ".env"
    if not env_path.exists():
        if args.finalize:
            raise SystemExit("Cannot finalize an uninitialized deployment")
        ai_path = args.root / ".ai-config.json"
        ai = json.loads(ai_path.read_text()) if ai_path.exists() else {}
        # The application permits only letters, digits and #&_; URL-safe tokens
        # can contain '-' and would be rejected by the administrator policy.
        password = secrets.token_hex(24)
        values = {
            "PUBLIC_IP": args.ip,
            "DEPLOY_ROOT": str(args.root),
            "RELEASE_TAG": args.release,
            "DB_ROOT_PASSWORD": secrets.token_hex(32),
            "DB_PASSWORD": secrets.token_hex(32),
            "REDIS_PASSWORD": secrets.token_hex(32),
            "JWT_SECRET": secrets.token_hex(48),
            "ADMIN_BOOTSTRAP_ENABLED": "true",
            "ADMIN_BOOTSTRAP_USERNAME": "learningadmin",
            "ADMIN_BOOTSTRAP_PASSWORD": password,
            "MAIL_USERNAME": "",
            "MAIL_AUTH_CODE": "",
            "AI_BASE_URL": ai.get("AI_BASE_URL", "https://api.river.ai/v1"),
            "AI_MODEL": ai.get("AI_MODEL", "deepseek-ai/DeepSeek-V4.1-Flash-1017"),
            "AI_API_KEY": ai.get("AI_API_KEY", ""),
        }
        for value in values.values():
            if any(character in str(value) for character in "\r\n\0'"):
                raise SystemExit("Configuration contains unsupported characters")
        # Single quotes prevent Compose from interpreting dollar signs in values.
        private_write(env_path, "".join(f"{key}='{value}'\n" for key, value in values.items()))
        private_write(args.root / "initial-admin.txt",
                      f"URL: https://{args.ip}\nUsername: learningadmin\nPassword: {password}\n"
                      "首次登录需要修改密码。\n")
        if ai_path.exists():
            ai_path.unlink()
        print("Initialized server-only configuration and administrator credential file")
    else:
        lines = env_path.read_text().splitlines()
        replacements = {"RELEASE_TAG": args.release}
        if args.finalize:
            replacements.update(ADMIN_BOOTSTRAP_ENABLED="false",
                                ADMIN_BOOTSTRAP_USERNAME="", ADMIN_BOOTSTRAP_PASSWORD="")
        updated = "\n".join(
            f"{line.split('=', 1)[0]}='{replacements[line.split('=', 1)[0]]}'"
            if line.split("=", 1)[0] in replacements else line for line in lines
        ) + "\n"
        with tempfile.NamedTemporaryFile(mode="w", dir=args.root, delete=False) as output:
            output.write(updated)
            temporary = output.name
        os.replace(temporary, env_path)
        print("Updated release configuration" if not args.finalize else "Disabled one-time administrator bootstrap")
    template = Path(__file__).with_name("nginx.conf.template").read_text()
    (args.root / "nginx.conf").write_text(template.replace("__PUBLIC_IP__", args.ip))


if __name__ == "__main__":
    main()
