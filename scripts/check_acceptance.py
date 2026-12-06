#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""验收用例自动核对脚本（MOD-09 交付物）。

用法
----
    # 1) 先准备干净数据（每次跑之前都要做，否则幂等类用例会对不上）
    mysql -uroot -p gym < db/demo_reset.sql
    mysql -uroot -p gym < db/seed.sql
    mysql -uroot -p gym < db/demo_fixtures.sql     # 至少执行段落 2、3、4、5

    # 2) 启动后端（gym.clock.mode 用 mock 并把时间固定为 2026-12-01T09:00:00）
    cd backend && mvn spring-boot:run

    # 3) 跑核对
    python scripts/check_acceptance.py
    python scripts/check_acceptance.py --only V1-1,V3-3,X-2
    python scripts/check_acceptance.py --list          # 只看清单，不发请求

结果含义
--------
    PASS    自动化断言通过
    FAIL    断言不通过（看 actual 那一行）
    SKIP    该行需要人工准备（路径里带 {id} 等），或本次未执行
    MANUAL  页面类用例，脚本不执行，按 note 手工核对后自己打勾

依赖：Python 3.8+ 标准库，无第三方包。只发 HTTP 请求，不碰数据库。
注意：本脚本需要真实后端 + 真实数据，**不要**在 mock 模式的前端下使用。
      本文件在提交时未做端到端联调（编写环境没有 MySQL），首次使用若报错请先看 --list 输出。
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
import urllib.error
import urllib.parse
import urllib.request
from decimal import Decimal, InvalidOperation

DEFAULT_CASES_FILES = ["scripts/acceptance_cases.csv", "acceptance_cases.csv"]
DEFAULT_BASE_URL = "http://localhost:8080/api"
DEFAULT_PASSWORD = "123456"
TIMEOUT = 10

GREEN, RED, YELLOW, DIM, RESET = (
    ("\033[32m", "\033[31m", "\033[33m", "\033[2m", "\033[0m")
    if (sys.stdout.isatty() and not os.environ.get("NO_COLOR")) else ("", "", "", "", "")
)


# --------------------------------------------------------------------------- #
# HTTP
# --------------------------------------------------------------------------- #
def http(method: str, url: str, headers: dict, body: bytes | None, timeout: int):
    """返回 (status, headers, text)。4xx/5xx 不抛异常，交给调用方判断。"""
    req = urllib.request.Request(url, data=body, method=method.upper())
    req.add_header("Accept", "application/json, text/csv, */*")
    req.add_header("User-Agent", "gym-acceptance-check/1.0")
    for k, v in (headers or {}).items():
        req.add_header(k, str(v))
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return resp.status, dict(resp.headers), resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, dict(e.headers or {}), (e.read() or b"").decode("utf-8", "replace")
    except urllib.error.URLError as e:
        raise SystemExit(
            "连不上后端：%s\n请先启动后端（cd backend && mvn spring-boot:run），"
            "或用 --base-url 指定地址。" % e.reason
        )


class Session:
    """按角色懒登录，缓存 token。"""

    def __init__(self, base_url: str, password: str, timeout: int):
        self.base_url = base_url.rstrip("/")
        self.password = password
        self.timeout = timeout
        self.tokens: dict[str, str | None] = {}

    def token(self, role: str) -> str | None:
        if not role or role == "-":
            return None
        if role not in self.tokens:
            payload = json.dumps(
                {"username": role, "password": self.password}, ensure_ascii=False
            ).encode("utf-8")
            status, _, text = http(
                "POST", self.base_url + "/auth/login",
                {"Content-Type": "application/json; charset=utf-8"},
                payload, self.timeout,
            )
            token = None
            try:
                body = json.loads(text)
                if body.get("code") == 0 and isinstance(body.get("data"), dict):
                    token = body["data"].get("token")
                else:
                    print("  %s[WARN]%s 账号 %s 登录失败：%s %s"
                          % (YELLOW, RESET, role, body.get("code"), body.get("message")))
            except json.JSONDecodeError:
                print("  %s[WARN]%s 账号 %s 登录返回非 JSON（HTTP %s）"
                      % (YELLOW, RESET, role, status))
            self.tokens[role] = token
        return self.tokens[role]

    def headers_for(self, role: str, extra: dict) -> dict:
        headers = dict(extra or {})
        token = self.token(role)
        if token:
            headers["Authorization"] = "Bearer " + token
        return headers


# --------------------------------------------------------------------------- #
# 断言
# --------------------------------------------------------------------------- #
def as_decimal(value):
    try:
        return Decimal(str(value))
    except (InvalidOperation, TypeError, ValueError):
        return None


def equal_loose(expected, actual) -> bool:
    """数值按十进制比较（80.00 == 80.0 == "80.00"），其余按字符串比较。"""
    de, da = as_decimal(expected), as_decimal(actual)
    if de is not None and da is not None:
        return de == da
    return str(expected).strip() == str(actual).strip()


def subset_match(expected, actual, path="") -> list[str]:
    """expected 是 actual 的子集；返回不满足的说明列表。

    约定：
      · `xxx_contains` 表示 actual["xxx"] 里包含该子串（用于 message 这类长文案）；
      · 其余键按十进制宽松比较。
    """
    problems: list[str] = []
    if isinstance(expected, dict):
        if not isinstance(actual, dict):
            return ["%s: 期望对象，实际 %r" % (path or "$", actual)]
        for key, exp in expected.items():
            if key in ("__body_contains__", "httpStatus", "contentType"):
                continue
            if key.endswith("_contains"):
                base = key[: -len("_contains")]
                haystack = actual.get(base)
                needle = str(exp)
                if needle not in str(haystack):
                    problems.append("%s.%s: 应包含 %r，实际 %r"
                                    % (path, base, needle, haystack))
                continue
            if key not in actual:
                problems.append("%s.%s: 字段缺失" % (path, key))
                continue
            problems += subset_match(exp, actual[key], "%s.%s" % (path, key))
        return problems
    if isinstance(expected, str):
        if expected == "__nonempty__":
            if actual is None or actual == "" or actual == [] or actual == {}:
                problems.append("%s: 期望非空，实际为空" % (path or "$"))
            return problems
        if expected == "__gt0__":
            num = as_decimal(actual)
            if num is None or num <= 0:
                problems.append("%s: 期望 > 0，实际 %r" % (path or "$", actual))
            return problems
    if not equal_loose(expected, actual):
        problems.append("%s: 期望 %r，实际 %r" % (path or "$", expected, actual))
    return problems


def check_case(case: dict, session: Session, timeout: int, dry_run: bool) -> tuple[str, str]:
    """返回 (状态, 说明)。状态 ∈ PASS / FAIL / SKIP。"""
    path = (case.get("path") or "").strip()
    if "{" in path:
        return "SKIP", "路径含占位符，需人工执行"
    if dry_run:
        return "SKIP", "dry-run：%s %s%s（角色 %s）" % (
            case.get("method", "GET"), session.base_url,
            normalize_path(session.base_url, path), case.get("role", "-"))

    raw_headers = (case.get("headers_json") or "").strip()
    raw_body = (case.get("body_json") or "").strip()
    extra_headers, body_obj = {}, None
    try:
        if raw_headers and raw_headers != "-":
            extra_headers = json.loads(raw_headers)
        if raw_body and raw_body != "-":
            body_obj = json.loads(raw_body)
    except json.JSONDecodeError as e:
        return "FAIL", "用例本身的 JSON 写错了：%s" % e

    headers = session.headers_for(case.get("role", "-"), extra_headers)
    body = None
    if body_obj is not None:
        body = json.dumps(body_obj, ensure_ascii=False).encode("utf-8")
        headers.setdefault("Content-Type", "application/json; charset=utf-8")

    url = session.base_url + normalize_path(session.base_url, path)

    status, resp_headers, text = http(case.get("method", "GET"), url, headers, body, timeout)
    content_type = (resp_headers.get("Content-Type") or "").lower()

    # ---- CSV 响应（提成导出） ----
    if "csv" in content_type:
        expect = json.loads(case["expect_json"]) if case.get("expect_json") else {}
        problems = []
        if "csv_contains" in expect:
            missing = [s for s in expect["csv_contains"] if s not in text]
            if missing:
                problems.append("CSV 缺少内容：%s" % missing)
        if "csv_line_count" in expect:
            lines = [ln for ln in text.replace("\ufeff", "").strip().splitlines() if ln.strip()]
            if len(lines) != int(expect["csv_line_count"]):
                problems.append("CSV 行数期望 %s，实际 %s"
                                % (expect["csv_line_count"], len(lines)))
        if problems:
            return "FAIL", "；".join(problems) + " | 前 200 字：%r" % text[:200]
        return "PASS", "CSV %s 行，含 %s" % (
            len([ln for ln in text.strip().splitlines() if ln.strip()]),
            expect.get("csv_contains"))

    # ---- 非 JSON（例如 /api/files 的真 403） ----
    try:
        body_json = json.loads(text)
    except json.JSONDecodeError:
        body_json = None

    if body_json is None:
        expect = json.loads(case["expect_json"]) if case.get("expect_json") else {}
        want_status = expect.get("httpStatus")
        if want_status is not None and str(want_status) != str(status):
            return "FAIL", "HTTP 状态期望 %s，实际 %s" % (want_status, status)
        if want_status is None:
            return "SKIP", "响应不是 JSON（HTTP %s），用例未声明 httpStatus" % status
        if "contentType" in expect and expect["contentType"] not in content_type:
            return "FAIL", "Content-Type 期望含 %r，实际 %r" % (expect["contentType"], content_type)
        return "PASS", "HTTP %s" % status

    # ---- 统一响应体 ----
    problems = []
    expect_code = (case.get("expect_code") or "").strip()
    actual_code = body_json.get("code")
    if expect_code and expect_code != "-":
        if not equal_loose(expect_code, actual_code):
            problems.append("code 期望 %s，实际 %r（message=%r）"
                            % (expect_code, actual_code, body_json.get("message")))

    expect_json = case.get("expect_json") or ""
    if expect_json and expect_json != "-":
        expect = json.loads(expect_json)
        if "__body_contains__" in expect:
            missing = [s for s in expect["__body_contains__"] if s not in text]
            if missing:
                problems.append("响应缺少内容：%s" % missing)
        # 业务字段都在统一响应体的 data 里，只有 code/message/traceId 在顶层
        payload = body_json.get("data")
        if not isinstance(payload, (dict, list)):
            payload = body_json
        rest = {k: v for k, v in expect.items() if k != "__body_contains__"}
        if rest:   # 只写了 __body_contains__ 时不要再做子集比对（列表响应会被误判）
            problems += subset_match(rest, payload)

    if problems:
        return "FAIL", "；".join(problems)
    return "PASS", "code=%s%s" % (
        actual_code,
        "" if actual_code == 0 else " message=%r" % body_json.get("message"))


# --------------------------------------------------------------------------- #
# 入口
# --------------------------------------------------------------------------- #
def normalize_path(base_url: str, path: str) -> str:
    """base-url 已经带 /api 时，避免拼成 /api/api/xxx。"""
    path = "/" + path.lstrip("/")
    if base_url.rstrip("/").endswith("/api") and path.startswith("/api/"):
        return path[4:]
    return path


def load_cases(path: str) -> list[dict]:
    with open(path, "r", encoding="utf-8-sig", newline="") as f:
        return [row for row in csv.DictReader(f)]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="健身房 SaaS 验收用例自动核对")
    parser.add_argument("--base-url", default=DEFAULT_BASE_URL)
    parser.add_argument("--cases", default=None, help="用例 CSV 路径")
    parser.add_argument("--password", default=DEFAULT_PASSWORD, help="4 个演示账号的统一密码")
    parser.add_argument("--only", default=None, help="只跑指定 case_id，逗号分隔")
    parser.add_argument("--list", action="store_true", help="只打印清单，不发请求")
    parser.add_argument("--dry-run", action="store_true", help="不发请求，只显示将要调用什么")
    parser.add_argument("--timeout", type=int, default=TIMEOUT)
    args = parser.parse_args(argv)

    cases_path = args.cases
    if not cases_path:
        for candidate in DEFAULT_CASES_FILES:
            try:
                load_cases(candidate)
                cases_path = candidate
                break
            except FileNotFoundError:
                continue
        if not cases_path:
            print("找不到 acceptance_cases.csv，请用 --cases 指定", file=sys.stderr)
            return 2

    cases = load_cases(cases_path)
    wanted = {c.strip() for c in args.only.split(",")} if args.only else None
    if wanted:
        cases = [c for c in cases if c["case_id"] in wanted]

    print("用例文件：%s（%d 条）" % (cases_path, len(cases)))
    print("接口地址：%s" % args.base_url)

    if args.list:
        for c in cases:
            print("  %-8s %-10s %-8s %-6s %-6s %s"
                  % (c["case_id"], c["req_id"], c["level"], c["method"], c["role"], c["path"]))
        return 0

    session = Session(args.base_url, args.password, args.timeout)
    stats = {"PASS": 0, "FAIL": 0, "SKIP": 0, "MANUAL": 0}
    failures: list[str] = []

    for case in cases:
        cid = case["case_id"]
        level = (case.get("level") or "").strip()
        title = case.get("scenario", "")
        if level != "api":
            stats["MANUAL"] += 1
            print("%s[MANUAL]%s %-8s %s" % (DIM, RESET, cid, title))
            continue
        try:
            verdict, detail = check_case(case, session, args.timeout, args.dry_run)
        except SystemExit:
            raise
        except Exception as e:  # noqa: BLE001  单个用例出错不影响其它用例
            verdict, detail = "FAIL", "执行异常：%s: %s" % (type(e).__name__, e)

        stats[verdict] += 1
        color = {"PASS": GREEN, "FAIL": RED, "SKIP": YELLOW}[verdict]
        print("%s[%s]%s %-8s %s" % (color, verdict, RESET, cid, title))
        print("         -> %s" % detail)
        if verdict == "FAIL":
            failures.append("%s %s：%s" % (cid, title, detail))
            note = (case.get("note") or "").strip()
            if note:
                print("         %s前置/说明：%s%s" % (DIM, note, RESET))

    total_api = stats["PASS"] + stats["FAIL"] + stats["SKIP"]
    print("\n" + "=" * 70)
    print("自动化用例 %d 条：通过 %d / 失败 %d / 跳过 %d"
          % (total_api, stats["PASS"], stats["FAIL"], stats["SKIP"]))
    print("需人工核对的页面用例 %d 条（按 note 逐项打勾）" % stats["MANUAL"])
    if failures:
        print("\n失败清单：")
        for item in failures:
            print("  - " + item)
        print("\n提示：幂等类用例（V12-*、V11-*）必须先 demo_reset + seed 再跑；"
              "冻结类用例（V4-*）要按 V4-1→V4-5 顺序执行。")
        return 1
    if stats["PASS"] == 0:
        print("\n本次没有任何自动化用例真正执行（全部被跳过或被过滤）。")
        return 0
    print("全部自动化用例通过 ✓")
    return 0


if __name__ == "__main__":
    sys.exit(main())
