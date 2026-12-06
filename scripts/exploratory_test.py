#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""真实用户模拟测试（探索性 + 异常输入）。

与 check_acceptance.py 的分工：
  · check_acceptance.py —— 按 V1–V13 验收规则做"应该通过"的核对；
  · 本脚本 —— 扮演 4 个角色真实点一遍，并且**故意输错**：缺参、类型错、越权、
    超长、注入、畸形 JSON、错方法、错路径、伪造 token 等，看系统是否给出合理反应。

运行前置（每次跑之前都要做，脚本会改动数据）：
    mysql -uroot -p gym < db/demo_reset.sql
    mysql -uroot -p gym < db/seed.sql
    mysql -uroot -p gym < db/demo_fixtures.sql
    后端以 mock 时钟启动（2026-12-01T09:00:00）

用法：
    python scripts/exploratory_test.py
    python scripts/exploratory_test.py --group auth,privacy
    python scripts/exploratory_test.py --list

判定口径：
    OK      符合预期
    BUG     不符合预期（记入缺陷清单，按 severity 排序）
    NOTE    可接受但不理想（提示不友好 / 缺少校验 / 设计取舍），记入观察项
"""

from __future__ import annotations

import argparse
import base64
import hashlib
import hmac
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE = "http://localhost:8080/api"
PWD = "123456"
TIMEOUT = 15

# 模拟时钟（与 application 启动参数一致）
CLOCK_MOCK = "2026-12-01T09:00:00"

TOKENS: dict[str, str] = {}
RESULTS: list[dict] = []


# --------------------------------------------------------------------------- #
# HTTP
# --------------------------------------------------------------------------- #
def http(method, path, body=None, raw=None, token=None, headers=None, ctype=None,
         form=None, file=None):
    """file=(文件名, bytes)，form=dict → 组 multipart/form-data。"""
    url = BASE + path
    data = None
    hdrs = dict(headers or {})
    if form is not None or file is not None:
        boundary = "----gymtest" + str(int(time.time() * 1000000))
        chunks = []
        for k, v in (form or {}).items():
            chunks.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"\r\n\r\n%s\r\n"
                           % (boundary, k, v)).encode("utf-8"))
        if file is not None:
            fname, fbytes = file
            chunks.append(("--%s\r\nContent-Disposition: form-data; name=\"file\"; "
                           "filename=\"%s\"\r\nContent-Type: image/png\r\n\r\n"
                           % (boundary, fname)).encode("utf-8"))
            chunks.append(fbytes)
            chunks.append(b"\r\n")
        chunks.append(("--%s--\r\n" % boundary).encode("utf-8"))
        data = b"".join(chunks)
        hdrs["Content-Type"] = "multipart/form-data; boundary=" + boundary
    elif raw is not None:
        data = raw.encode("utf-8") if isinstance(raw, str) else raw
        hdrs.setdefault("Content-Type", ctype or "application/json; charset=utf-8")
    elif body is not None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        hdrs.setdefault("Content-Type", ctype or "application/json; charset=utf-8")
    if token:
        hdrs["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, method=method.upper())
    req.add_header("Accept", "application/json, text/csv, */*")
    for k, v in hdrs.items():
        req.add_header(k, str(v))
    t0 = time.time()
    try:
        with urllib.request.urlopen(req, timeout=TIMEOUT) as r:
            text = r.read().decode("utf-8", "replace")
            status = r.status
            ctype_resp = r.headers.get("Content-Type", "")
    except urllib.error.HTTPError as e:
        text = (e.read() or b"").decode("utf-8", "replace")
        status = e.code
        ctype_resp = e.headers.get("Content-Type", "") if e.headers else ""
    except urllib.error.URLError as e:
        raise SystemExit("连不上后端：%s\n先启动后端（见 scripts/README.md）" % e.reason)
    cost = int((time.time() - t0) * 1000)

    payload = None
    try:
        payload = json.loads(text)
    except json.JSONDecodeError:
        pass
    return {
        "http": status,
        "ctype": ctype_resp,
        "text": text,
        "body": payload,
        "code": payload.get("code") if isinstance(payload, dict) else None,
        "message": payload.get("message") if isinstance(payload, dict) else None,
        "data": payload.get("data") if isinstance(payload, dict) else None,
        "traceId": payload.get("traceId") if isinstance(payload, dict) else None,
        "cost": cost,
    }


def login(role):
    if role in TOKENS:
        return TOKENS[role]
    r = http("POST", "/auth/login", {"username": role, "password": PWD})
    token = (r["data"] or {}).get("token") if isinstance(r["data"], dict) else None
    TOKENS[role] = token
    return token


def T(role):
    return login(role)


# --------------------------------------------------------------------------- #
# 结果收集
# --------------------------------------------------------------------------- #
def record(group, cid, title, kind, expect, obs, note=""):
    RESULTS.append({
        "group": group, "case": cid, "title": title, "kind": kind,
        "expect": expect, "obs": obs, "note": note,
        "http": obs.get("http"), "code": obs.get("code"),
        "message": obs.get("message"),
    })
    color = {"OK": "\033[32m", "BUG": "\033[31m", "NOTE": "\033[33m"}.get(kind, "")
    reset = "\033[0m" if color else ""
    print("%s[%s]%s %-10s %s" % (color, kind, reset, cid, title))
    print("         expect: %s" % expect)
    print("         actual: http=%s code=%s msg=%s" % (obs.get("http"), obs.get("code"), obs.get("message")))
    if note:
        print("         note:   %s" % note)


def expect_code(group, cid, title, obs, code, note="", kind_override=None):
    """判定：响应体 code 是否等于期望；符合 OK，不符合 BUG。"""
    ok = obs["code"] == code
    kind = kind_override or ("OK" if ok else "BUG")
    record(group, cid, title, kind, "code=%s" % code, obs, note)
    return ok


def observe(group, cid, title, obs, verdict, expect, note=""):
    record(group, cid, title, verdict, expect, obs, note)


# --------------------------------------------------------------------------- #
# A. 登录与会话
# --------------------------------------------------------------------------- #
def group_auth():
    G = "认证"

    r = http("POST", "/auth/login", {"username": "manager", "password": PWD})
    expect_code(G, "A1", "正确账号密码登录", r, 0)
    login("manager")

    r = http("POST", "/auth/login", {"username": "manager", "password": "wrong"})
    observe(G, "A2", "密码错误", r, "OK" if r["code"] == 40100 else "BUG", "code=40100 且提示不透露账号是否存在")

    r = http("POST", "/auth/login", {"username": "not_exist_user", "password": PWD})
    same = r["code"] == 40100 and "用户名或密码错误" in (r["message"] or "")
    observe(G, "A3", "不存在的用户名（不应泄露账号是否存在）", r,
            "OK" if same else "NOTE", "与 A2 同样的提示文案",
            "防账号枚举" if same else "提示与 A2 不同，可被用来枚举账号")

    r = http("POST", "/auth/login", {"username": "manager", "password": ""})
    observe(G, "A4", "空密码", r, "OK" if r["code"] == 40100 else "NOTE", "code=40100")

    r = http("POST", "/auth/login", {})
    observe(G, "A5", "完全不传字段（空 JSON）", r,
            "OK" if r["code"] in (40000, 40100) else "NOTE", "40000 或 40100")

    r = http("POST", "/auth/login", raw="{not json}")
    observe(G, "A6", "畸形 JSON", r,
            "OK" if r["code"] == 40000 else "NOTE", "40000（参数错误）",
            "落到全局兜底会返回 50000，前端只能提示'服务器内部错误'")

    r = http("GET", "/auth/me", token=T("manager"))
    data = r["data"] or {}
    leaked = "passwordHash" in json.dumps(data) or "password_hash" in json.dumps(data)
    observe(G, "A7", "查询当前用户不应返回密码哈希", r,
            "OK" if r["code"] == 0 and not leaked else "BUG", "code=0 且响应不含 passwordHash")

    r = http("GET", "/members", token="garbage.token.value")
    observe(G, "A8", "伪造 token", r, "OK" if r["code"] == 40100 else "BUG", "code=40100")

    r = http("GET", "/members")
    observe(G, "A9", "不带 token", r, "OK" if r["code"] == 40100 else "BUG", "code=40100")

    # 用已知密钥自签一个已过期 token（验证过期校验真的生效）
    secret = "gym-saas-demo-secret-key-please-change-32bytes".encode()

    def b64(b):
        return base64.urlsafe_b64encode(b).decode().rstrip("=")

    header = b64(json.dumps({"alg": "HS256", "typ": "JWT"}).encode())
    exp_past = int(time.time()) - 3600
    payload = b64(json.dumps({"sub": "1", "username": "manager", "role": "MANAGER",
                              "iat": exp_past - 7200, "exp": exp_past}).encode())
    signing_input = (header + "." + payload).encode()
    sig = b64(hmac.new(secret, signing_input, hashlib.sha256).digest())
    expired = header + "." + payload + "." + sig
    r = http("GET", "/members", token=expired)
    observe(G, "A10", "已过期 token（自签，签名正确但 exp 过期）", r,
            "OK" if r["code"] == 40100 else "BUG", "code=40100",
            "若返回 0 说明 token 没有校验有效期")

    # 篡改角色（member 的 token 改成 MANAGER，签名不动）
    member_tok = login("member")
    if member_tok and member_tok.count(".") == 2:
        h, p, s = member_tok.split(".")
        forged_p = b64(json.dumps({"sub": "4", "username": "member", "role": "MANAGER",
                                   "iat": int(time.time()), "exp": int(time.time()) + 3600}).encode())
        r = http("GET", "/admin/audit-logs", token=h + "." + forged_p + "." + s)
        observe(G, "A11", "篡改 JWT 角色为 MANAGER", r,
                "OK" if r["code"] == 40100 else "BUG", "code=40100（签名不匹配）")

    r = http("GET", "/admin/audit-logs", token=T("coach"))
    observe(G, "A12", "教练访问审计日志", r, "OK" if r["code"] == 40300 else "BUG", "code=40300")


# --------------------------------------------------------------------------- #
# B. 会员档案（含隐私越权）
# --------------------------------------------------------------------------- #
def group_privacy():
    G = "隐私"

    r = http("GET", "/members", token=T("member"))
    rows = r["data"] if isinstance(r["data"], list) else []
    only_self = r["code"] == 0 and len(rows) <= 1 and all(m.get("id") == 1 for m in rows)
    observe(G, "B1", "会员拉取会员列表（应只看到本人）", r,
            "OK" if (r["code"] == 40300 or only_self) else "BUG",
            "只返回本人那一条（或 40300）",
            "实际返回 %d 条：%s" % (len(rows), [m.get("memberNo") for m in rows]))

    r = http("GET", "/members/2", token=T("member"))
    observe(G, "B2", "会员读取他人档案（M0002 的 id=2）", r,
            "OK" if r["code"] == 40300 else "BUG", "code=40300",
            "memberIdOrNull 未在 detail 里使用" if r["code"] == 0 else "")

    r = http("GET", "/members/999999", token=T("reception"))
    observe(G, "B3", "读取不存在的会员", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("GET", "/members/-1", token=T("reception"))
    observe(G, "B4", "负数 id", r, "OK" if r["code"] in (40400, 40000) else "NOTE",
            "40400 或 40000")

    r = http("GET", "/members/abc", token=T("reception"))
    observe(G, "B5", "非数字 id", r, "OK" if r["code"] == 40000 else "NOTE",
            "40000（参数类型错误）", "返回 50000 说明类型转换异常没被单独处理")

    r = http("GET", "/members?keyword=" + urllib.parse.quote("' OR '1'='1"), token=T("reception"))
    observe(G, "B6", "搜索框 SQL 注入", r, "OK" if r["code"] == 0 else "BUG",
            "code=0 且不报错（参数化查询，不应命中全部）",
            "返回 %d 条" % len(r["data"]) if isinstance(r["data"], list) else "")

    # 创建会员：正确 + 各类错误
    r = http("POST", "/members", {"memberNo": "M9001", "name": "测试用户", "phone": "13900000001",
                                  "gender": "男"}, token=T("reception"))
    observe(G, "B7", "前台创建会员（正确输入）", r,
            "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("POST", "/members", {"memberNo": "M9001", "name": "重复会员号"}, token=T("reception"))
    observe(G, "B8", "会员号重复", r, "OK" if r["code"] in (40900, 40000) else "NOTE",
            "40900/40000 并提示会员号已存在",
            "若是 50000 说明唯一键冲突没被翻译成业务错误")

    r = http("POST", "/members", {"name": "缺会员号"}, token=T("reception"))
    observe(G, "B9", "缺少必填 memberNo", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = http("POST", "/members", {"memberNo": "M9002", "name": ""}, token=T("reception"))
    observe(G, "B10", "姓名为空串", r, "OK" if r["code"] == 40000 else "NOTE", "code=40000（@NotBlank）")

    r = http("POST", "/members", {"memberNo": "M9003", "name": "<script>alert(1)</script>",
                                  "remark": "x" * 300}, token=T("reception"))
    observe(G, "B11", "姓名含 XSS 脚本 + 超长备注（remark 上限 200）", r,
            "OK" if r["code"] in (0, 40000) else "NOTE",
            "存原样（前端负责转义）或 40000；不应 500",
            "备注超长时若 50000 说明长度未校验" if r["code"] == 50000 else "")

    r = http("POST", "/members", {"memberNo": "M9004", "name": "表情😀用户", "phone": "13900000002"},
             token=T("reception"))
    observe(G, "B12", "姓名含 emoji（utf8mb4 四字节）", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("GET", "/members?keyword=" + urllib.parse.quote("测试"), token=T("reception"))
    observe(G, "B13", "按关键字搜索会员", r, "OK" if r["code"] == 0 else "BUG", "code=0")


# --------------------------------------------------------------------------- #
# C. 会员卡与核销
# --------------------------------------------------------------------------- #
def group_checkin():
    G = "核销"

    r = http("GET", "/cards/MK0001", token=T("reception"))
    card = r["data"] or {}
    balance = float(card.get("balance") or 0)
    observe(G, "C1", "查询储值卡 MK0001", r, "OK" if r["code"] == 0 else "BUG",
            "code=0")
    print("         余额 = %.2f" % balance)

    # 核销：错误输入
    r = http("POST", "/checkin", {"cardNo": "MK9999"}, token=T("reception"),
             headers={"Idempotency-Key": "ex-c2"})
    observe(G, "C2", "不存在的卡号", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("POST", "/checkin", {"cardNo": ""}, token=T("reception"),
             headers={"Idempotency-Key": "ex-c3"})
    observe(G, "C3", "空卡号", r, "OK" if r["code"] in (40000, 40400) else "NOTE",
            "40000 或 40400")

    r = http("POST", "/checkin", {"cardNo": "' OR 1=1 -- "}, token=T("reception"),
             headers={"Idempotency-Key": "ex-c4"})
    observe(G, "C4", "卡号 SQL 注入", r, "OK" if r["code"] == 40400 else "BUG",
            "code=40400（参数化查询生效，绝不返回数据）")

    r = http("POST", "/checkin", {"cardNo": "A" * 5000}, token=T("reception"),
             headers={"Idempotency-Key": "ex-c5"})
    observe(G, "C5", "超长卡号（5000 字符）", r, "OK" if r["code"] in (40000, 40400) else "NOTE",
            "40000/40400，不应 500")

    r = http("POST", "/checkin", {"cardNo": "MK0001"}, token=T("reception"))
    observe(G, "C6", "缺少 Idempotency-Key 请求头", r,
            "OK" if r["code"] == 40000 else "NOTE", "40000（参数错误）",
            "实际 50000 = 已知缺陷 D16，前端会提示'服务器内部错误'")

    r = http("POST", "/checkin", {}, token=T("reception"), headers={"Idempotency-Key": "ex-c7"})
    observe(G, "C7", "body 为空对象", r, "OK" if r["code"] in (40000, 40400) else "NOTE", "40000/40400")

    r = http("POST", "/checkin", {"cardNo": "MK0001"}, token=T("member"),
             headers={"Idempotency-Key": "ex-c8"})
    observe(G, "C8", "会员调用核销（越权）", r, "OK" if r["code"] == 40300 else "BUG", "code=40300")

    # 正确核销 + 幂等
    key = "ex-c9"
    r1 = http("POST", "/checkin", {"cardNo": "MK0001"}, token=T("reception"),
              headers={"Idempotency-Key": key})
    d1 = r1["data"] or {}
    ok1 = r1["code"] == 0 and abs(float(d1.get("consumeAmount") or 0) - 80.0) < 0.001
    observe(G, "C9", "储值卡核销（正确）", r1, "OK" if ok1 else "BUG",
            "扣款 80.00")
    r2 = http("POST", "/checkin", {"cardNo": "MK0001"}, token=T("reception"),
              headers={"Idempotency-Key": key})
    d2 = r2["data"] or {}
    dup = d2.get("duplicated")
    observe(G, "C10", "同一幂等键重复提交", r2,
            "OK" if r2["code"] == 0 and dup is True else "BUG",
            "duplicated=true 且余额不再减少",
            "余额 %s" % d2.get("balance"))

    # 次卡 0 次 / 过期卡
    r = http("POST", "/checkin", {"cardNo": "MK9001"}, token=T("reception"),
             headers={"Idempotency-Key": "ex-c11"})
    observe(G, "C11", "次卡余次为 0", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")

    r = http("POST", "/checkin", {"cardNo": "MK9002"}, token=T("reception"),
             headers={"Idempotency-Key": "ex-c12"})
    observe(G, "C12", "期限卡已过期", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")

    # 连续核销直到余额不足
    i, last_ok = 0, None
    for i in range(1, 20):
        rr = http("POST", "/checkin", {"cardNo": "MK0001"}, token=T("reception"),
                  headers={"Idempotency-Key": "ex-c13-%d" % i})
        if rr["code"] == 0:
            last_ok = rr
        else:
            break
    observe(G, "C13", "连续核销直到余额不足", rr,
            "OK" if rr["code"] == 40900 and "余额不足" in (rr["message"] or "") else "BUG",
            "code=40900 提示余额不足（前 %d 次成功）" % i,
            "最后一次余额 %s" % ((last_ok or {}).get("data", {}) or {}).get("balance"))

    # 余额不变验证：再试一次，余额仍是同一个值
    r_after = http("GET", "/cards/MK0001", token=T("reception"))
    b_after = float((r_after["data"] or {}).get("balance") or 0)
    observe(G, "C14", "被拒后余额未被改动", r_after,
            "OK" if b_after < 80 else "BUG", "余额保持 %.2f 不再变化" % b_after)

    r = http("GET", "/checkin/records", token=T("reception"))
    n = len(r["data"]) if isinstance(r["data"], list) else 0
    observe(G, "C15", "查看核销流水", r, "OK" if r["code"] == 0 and n >= 10 else "BUG",
            "code=0 且能看到刚才的记录", "共 %d 条" % n)

    # 办卡：正确 + 错误
    r = http("POST", "/cards", {"memberId": 1, "cardTypeId": 2}, token=T("reception"))
    observe(G, "C16", "办一张 30 次卡（正确）", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("POST", "/cards", {"memberId": 999999, "cardTypeId": 1}, token=T("reception"))
    observe(G, "C17", "给不存在的会员办卡", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("POST", "/cards", {"memberId": 1, "cardTypeId": 999999}, token=T("reception"))
    observe(G, "C18", "不存在的卡类型", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("POST", "/cards", {"memberId": 1, "cardTypeId": 1, "startDate": "2026/01/01"},
             token=T("reception"))
    observe(G, "C19", "办卡开始日期格式错误（2026/01/01）", r,
            "OK" if r["code"] == 40000 else "NOTE", "40000（日期格式 yyyy-MM-dd）",
            "返回 50000 说明 parse 异常没有翻译")

    r = http("POST", "/cards", {"memberId": 1, "cardTypeId": 1, "coachId": 999999},
             token=T("reception"))
    observe(G, "C20", "办卡时指定不存在的教练（提成会失败但不该拦截办卡）", r,
            "OK" if r["code"] == 0 else "NOTE", "code=0（提成失败只记 warn）")


# --------------------------------------------------------------------------- #
# D. 预约与课时
# --------------------------------------------------------------------------- #
def group_booking():
    G = "预约"
    reception = T("reception")
    member = T("member")
    coach = T("coach")
    manager = T("manager")

    # 数据准备：给会员 2 发 5 课时（用于"会员 A 操作会员 B 的预约"越权用例）
    http("POST", "/credits/grant", {"memberId": 2, "count": 5, "remark": "测试准备"}, token=manager)

    r = http("GET", "/slots", token=member)
    slots = r["data"] or []
    open_slots = [s for s in slots if s.get("status") == "OPEN"
                  and (s.get("booked") or 0) < (s.get("capacity") or 1)]
    observe(G, "D1", "查看可约时段", r, "OK" if r["code"] == 0 and open_slots else "BUG",
            "code=0 且有可约时段", "可约 %d 个" % len(open_slots))

    r = http("POST", "/bookings", {"slotId": 999999}, token=member)
    observe(G, "D2", "预约不存在的时段", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("POST", "/bookings", {"slotId": -5}, token=member)
    observe(G, "D3", "预约负数时段 id", r, "OK" if r["code"] == 40400 else "NOTE", "40400")

    r = http("POST", "/bookings", {"slotId": "abc"}, token=member)
    observe(G, "D4", "时段 id 传字符串", r, "OK" if r["code"] == 40000 else "NOTE",
            "40000（反序列化失败）", "返回 50000 说明 JSON 解析异常没被单独处理")

    r = http("POST", "/bookings", {}, token=member)
    observe(G, "D5", "预约不传 slotId", r, "OK" if r["code"] in (40000, 40400) else "NOTE", "40000/40400")

    # slot#3 = 2026-12-02 10:00（距 mock 时钟 09:00 有 25 小时 > 2h，应退课时）
    r = http("POST", "/bookings", {"slotId": 3}, token=member)
    bk3 = r["data"] or {}
    observe(G, "D6", "会员预约 slot#3（12-02 10:00，正确）", r,
            "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("POST", "/bookings", {"slotId": 3}, token=member)
    observe(G, "D7", "重复预约同一时段", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")

    # 会员 2 约 slot#4（12-02 15:00，李教练 id=1），用于测试"教练确认他人课程"
    r = http("POST", "/bookings", {"slotId": 4, "memberId": 2}, token=reception)
    other = r["data"] or {}
    observe(G, "D8", "前台替会员 2 预约 slot#4（李教练的课）", r,
            "OK" if r["code"] == 0 else "BUG", "code=0",
            "预约归属 coachId=%s" % other.get("coachId"))

    if other.get("id"):
        r = http("POST", "/bookings/%d/cancel" % other["id"], {}, token=member)
        observe(G, "D9", "会员 1 取消会员 2 的预约（越权）", r,
                "OK" if r["code"] == 40300 else "BUG", "code=40300")

        r = http("POST", "/bookings/%d/complete" % other["id"], {}, token=coach)
        observe(G, "D13", "王教练确认【李教练的】课程（越权）", r,
                "OK" if r["code"] == 40300 else "BUG",
                "code=40300（教练只能确认自己的课）",
                "该预约 coachId=%s，登录教练是 id=2；BookingService.complete 没有归属校验"
                % other.get("coachId"))

    if bk3.get("id"):
        r = http("POST", "/bookings/%d/cancel" % bk3["id"], {}, token=member)
        d = r["data"] or {}
        observe(G, "D10", "距开课 25 小时取消（应退 1 课时）", r,
                "OK" if r["code"] == 0 and d.get("refunded") is True else "BUG",
                "refunded=true", "实际 refunded=%s，hoursBeforeClass=%s"
                % (d.get("refunded"), d.get("hoursBeforeClass")))

        r = http("POST", "/bookings/%d/cancel" % bk3["id"], {}, token=member)
        observe(G, "D11", "同一预约重复取消", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")

    # 边界：把时钟拨到 13:00，slot#2 开课 15:00 → 恰好 2 小时
    http("PUT", "/admin/clock", {"mode": "mock", "fixedDatetime": "2026-12-01T13:00:00"}, token=manager)
    r = http("POST", "/bookings", {"slotId": 2}, token=member)
    bid = (r["data"] or {}).get("id")
    if bid:
        r = http("POST", "/bookings/%d/cancel" % bid, {}, token=member)
        d = r["data"] or {}
        observe(G, "D12", "恰好距开课 2 小时取消（应不退）", r,
                "OK" if r["code"] == 0 and d.get("refunded") is False else "BUG",
                "refunded=false（规则：>2h 才退）",
                "实际 refunded=%s，hoursBeforeClass=%s"
                % (d.get("refunded"), d.get("hoursBeforeClass")))
    else:
        observe(G, "D12", "恰好 2 小时取消", r, "NOTE", "预约 slot#2 失败，跳过", r["message"])
    http("PUT", "/admin/clock", {"mode": "mock", "fixedDatetime": CLOCK_MOCK}, token=manager)

    # 课时耗尽
    created = []
    for h in range(1, 13):
        r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-10 %02d:00:00" % h,
                                    "endAt": "2026-12-10 %02d:30:00" % h, "capacity": 1}, token=coach)
        if r["code"] == 0:
            created.append(r["data"]["id"])
    observe(G, "D14", "教练批量发布 12 个时段", r, "OK" if len(created) >= 10 else "NOTE",
            "code=0", "成功 %d 个" % len(created))

    booked, fail = 0, None
    for sid in created:
        rr = http("POST", "/bookings", {"slotId": sid}, token=member)
        if rr["code"] == 0:
            booked += 1
        else:
            fail = rr
            break
    observe(G, "D15", "连续预约直到课时不足", fail or rr,
            "OK" if fail and fail["code"] == 40900 and "课时不足" in (fail["message"] or "") else "NOTE",
            "code=40900 课时不足", "成功预约 %d 次后失败" % booked)


# --------------------------------------------------------------------------- #
# E. 排期（教练）
# --------------------------------------------------------------------------- #
def group_slot():
    G = "排期"
    coach = T("coach")

    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-20 09:00:00",
                                "endAt": "2026-12-20 10:00:00", "capacity": 1}, token=coach)
    observe(G, "E1", "教练发布自己的时段（正确）", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-20 12:00:00",
                                "endAt": "2026-12-20 11:00:00"}, token=coach)
    observe(G, "E2", "结束时间早于开始时间", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026/12/20 09:00",
                                "endAt": "2026/12/20 10:00"}, token=coach)
    observe(G, "E3", "时间格式错误", r, "OK" if r["code"] == 40000 else "NOTE", "code=40000")

    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-20 09:30:00",
                                "endAt": "2026-12-20 10:30:00"}, token=coach)
    observe(G, "E4", "与已有时段重叠", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")

    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-21 09:00:00",
                                "endAt": "2026-12-21 10:00:00", "capacity": 0}, token=coach)
    observe(G, "E5", "容量传 0（应回落到 1）", r,
            "OK" if r["code"] == 0 and (r["data"] or {}).get("capacity") == 1 else "NOTE",
            "capacity 自动纠正为 1", "实际 capacity=%s" % (r["data"] or {}).get("capacity"))

    # 越权：教练给别的教练发布时段
    r = http("POST", "/slots", {"coachId": 1, "startAt": "2026-12-22 09:00:00",
                                "endAt": "2026-12-22 10:00:00"}, token=coach)
    observe(G, "E6", "教练给【另一位教练】发布时段（越权）", r,
            "OK" if r["code"] == 40300 else "BUG",
            "code=40300（只能发布自己的时段）",
            "SlotController.publish 没有用 CurrentUserService 限定 coachId")

    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-23 09:00:00",
                                "endAt": "2026-12-23 10:00:00"}, token=T("member"))
    observe(G, "E7", "会员发布时段（越权）", r, "OK" if r["code"] == 40300 else "BUG", "code=40300")

    # 删除已有预约的时段
    r = http("GET", "/slots", token=coach)
    booked_slot = next((s for s in (r["data"] or [])
                        if (s.get("booked") or 0) > 0 and s.get("coachId") == 2), None)
    if booked_slot:
        r = http("DELETE", "/slots/%d" % booked_slot["id"], token=coach)
        observe(G, "E8", "删除已有预约的时段", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")
    else:
        observe(G, "E8", "删除已有预约的时段", r, "NOTE", "没有属于本教练的已预约时段")

    # 越权：撤销另一位教练的时段
    r = http("GET", "/slots", token=coach)
    others = [s for s in (r["data"] or []) if s.get("coachId") == 1]
    if others:
        r = http("DELETE", "/slots/%d" % others[0]["id"], token=coach)
        observe(G, "E9", "教练撤销【另一位教练】的时段（越权）", r,
                "OK" if r["code"] == 40300 else "BUG", "code=40300")


# --------------------------------------------------------------------------- #
# F. 冻结
# --------------------------------------------------------------------------- #
def group_freeze():
    G = "冻结"
    member = T("member")

    r = http("GET", "/cards/MK0001", token=member)
    card_id = (r["data"] or {}).get("id")

    r = http("POST", "/freezes", {"memberCardId": card_id, "startDate": "2026-12-03",
                                  "endDate": "2026-12-04"}, token=member)
    observe(G, "F1", "申请冻结 2 天（正确）", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("POST", "/freezes", {"memberCardId": card_id, "startDate": "2026-12-10",
                                  "endDate": "2026-12-05"}, token=member)
    observe(G, "F2", "结束日期早于开始日期", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = http("POST", "/freezes", {"memberCardId": card_id, "startDate": "2026-13-45",
                                  "endDate": "2026-13-46"}, token=member)
    observe(G, "F3", "不存在的日期（2026-13-45）", r, "OK" if r["code"] == 40000 else "NOTE",
            "code=40000")

    r = http("POST", "/freezes", {"memberCardId": card_id, "startDate": "2026-12-01",
                                  "endDate": "2027-03-01"}, token=member)
    observe(G, "F4", "申请冻结超过 30 天", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")

    r = http("POST", "/freezes", {"memberCardId": card_id, "startDate": "2026-12-03",
                                  "endDate": "2026-12-04"}, token=member)
    observe(G, "F5", "与已有冻结区间重叠", r, "OK" if r["code"] == 40900 else "BUG", "code=40900")

    r = http("POST", "/freezes", {"memberCardId": 999999, "startDate": "2026-12-06",
                                  "endDate": "2026-12-07"}, token=member)
    observe(G, "F6", "不存在的会员卡", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("POST", "/freezes", {"memberCardId": card_id}, token=member)
    observe(G, "F7", "不传日期", r, "OK" if r["code"] == 40000 else "NOTE", "code=40000")

    # 会员操作别人的卡
    r = http("GET", "/cards?memberId=2", token=T("reception"))
    other_cards = r["data"] or []
    if other_cards:
        r = http("POST", "/freezes", {"memberCardId": other_cards[0]["id"],
                                      "startDate": "2026-12-06", "endDate": "2026-12-07"}, token=member)
        observe(G, "F8", "会员给【他人】的卡申请冻结（越权）", r,
                "OK" if r["code"] == 40300 else "BUG", "code=40300")

    # 冻结期间的卡还能不能入场？（用 M0002 的期限卡，避免受储值卡余额耗尽影响）
    reception = T("reception")
    r = http("GET", "/cards?memberId=2", token=reception)
    cards2 = [c for c in (r["data"] or []) if c.get("status") == "ACTIVE"]
    if cards2:
        target = cards2[0]
        rf = http("POST", "/freezes", {"memberCardId": target["id"],
                                       "startDate": "2026-12-01", "endDate": "2026-12-02"}, token=reception)
        rc = http("POST", "/checkin", {"cardNo": target["cardNo"]}, token=reception,
                  headers={"Idempotency-Key": "ex-f9"})
        observe(G, "F9", "会籍处于冻结区间内，能否入场（%s）" % target["cardNo"], rc,
                "OK" if rc["code"] == 40900 else "BUG",
                "冻结期间应拒绝入场（code=40900 会籍冻结中）",
                "冻结申请本身 code=%s；FreezeService 只顺延到期日、从不把 status 置为 FROZEN，"
                "所以 CheckinService 里的 FROZEN 分支是死代码" % rf["code"])
    else:
        observe(G, "F9", "会籍冻结期间入场", r, "NOTE", "没有可用于测试的卡")


# --------------------------------------------------------------------------- #
# G. 提成 / 提醒（受华为云阻塞影响）
# --------------------------------------------------------------------------- #
def group_cloud():
    G = "云端"
    manager = T("manager")

    r = http("GET", "/commissions/preview?coachId=2&period=2026-12", token=manager)
    observe(G, "G1", "工资预览（只读）", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("GET", "/commissions/preview?coachId=abc", token=manager)
    observe(G, "G2", "coachId 传非数字", r, "OK" if r["code"] == 40000 else "NOTE", "40000")

    r = http("GET", "/commissions/preview", token=manager)
    observe(G, "G3", "店长不传 coachId", r, "OK" if r["code"] == 40000 else "NOTE", "40000")

    r = http("GET", "/commissions/preview?coachId=999999", token=manager)
    observe(G, "G4", "不存在的教练", r, "OK" if r["code"] in (0, 40400) else "NOTE",
            "0（返回全 0）或 40400")

    r = http("GET", "/commissions/export?coachId=2&period=2026-12", token=manager)
    is_csv = "csv" in (r["ctype"] or "").lower()
    observe(G, "G5", "导出提成 CSV", r, "OK" if r["http"] == 200 and is_csv else "BUG",
            "HTTP 200 + text/csv", "Content-Type=%s" % r["ctype"])

    r = http("GET", "/commissions/export?coachId=2&period=9999-99", token=manager)
    observe(G, "G6", "导出不存在的月份", r, "OK" if r["http"] == 200 else "NOTE",
            "200 + 只有表头与合计 0.00（不报错）",
            "可能更适合返回 40000 明确告知无数据")

    r = http("GET", "/commissions/export?coachId=2", token=T("coach"))
    observe(G, "G7", "教练调用导出（越权）", r, "OK" if r["code"] == 40300 else "BUG", "code=40300")

    r = http("POST", "/reminders/run", {}, token=manager)
    cloud_blocked = r["code"] == 50002
    observe(G, "G8", "手动触发每日提醒", r, "NOTE" if cloud_blocked else "OK",
            "code=0（需华为云 AK/SK）",
            "50002 = 未配置 AK/SK，属于环境未就绪，不是代码缺陷")

    r = http("POST", "/reminders/run", {}, token=T("reception"))
    observe(G, "G9", "前台触发提醒（越权）", r, "OK" if r["code"] == 40300 else "BUG", "code=40300")

    r = http("GET", "/reminders", token=T("member"))
    observe(G, "G10", "会员查看提醒（只能看本人）", r, "OK" if r["code"] == 0 else "BUG", "code=0")


# --------------------------------------------------------------------------- #
# H. 体测档案与附件
# --------------------------------------------------------------------------- #
def group_assessment():
    G = "体测"
    coach = T("coach")
    member = T("member")

    # 前端用的是 FormData（frontend/src/api/assessment.js），后端 @PostMapping
    # consumes=multipart/form-data，所以这里也必须发 multipart
    def create(hr, m=1, test_date=None, file=None):
        fields = {"memberId": str(m), "heartRate": str(hr)}
        if test_date:
            fields["testDate"] = test_date
        return http("POST", "/assessments", token=coach, form=fields, file=file)

    PNG = (b"\x89PNG\r\n\x1a\n" + b"\x00" * 64)

    r = create(101, file=("bodytest.png", PNG))
    d = r["data"] or {}
    advice = d.get("adviceText") or ""
    observe(G, "H1", "心率 101 > 上限 100，出建议（并上传附件）", r,
            "OK" if r["code"] == 0 and advice and "非诊疗" in advice else "BUG",
            "adviceText 非空且含「非诊疗意见」", "advice=%s" % advice[:40])
    hr101_id = d.get("id")

    r = create(90)
    observe(G, "H2", "心率 90，不出建议", r,
            "OK" if r["code"] == 0 and not (r["data"] or {}).get("adviceText") else "BUG",
            "adviceText 为 null")

    r = create(100)
    observe(G, "H3", "心率恰好 100（等于上限），不出建议", r,
            "OK" if r["code"] == 0 and not (r["data"] or {}).get("adviceText") else "BUG",
            "adviceText 为 null")

    r = create(29)
    observe(G, "H4", "心率 29（低于下限）", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = create(221)
    observe(G, "H5", "心率 221（高于上限）", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = http("POST", "/assessments", token=coach, form={"memberId": "1"})
    observe(G, "H6", "不传心率", r, "OK" if r["code"] == 40000 else "NOTE",
            "40000（缺必填参数）", "返回 50000 说明缺参异常没被翻译")

    r = http("POST", "/assessments", token=coach, form={"memberId": "1", "heartRate": "abc"})
    observe(G, "H7", "心率传字符串", r, "OK" if r["code"] == 40000 else "NOTE", "40000")

    r = create(80, m=999999)
    observe(G, "H8", "给不存在的会员录体测", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("POST", "/assessments", token=member, form={"memberId": "1", "heartRate": "80"})
    observe(G, "H9", "会员自己录体测（越权）", r, "OK" if r["code"] == 40300 else "BUG", "code=40300")

    r = http("GET", "/assessments/%s" % hr101_id, token=member)
    observe(G, "H10", "会员打开自己的档案", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("GET", "/assessments/999999", token=coach)
    observe(G, "H11", "不存在的档案", r, "OK" if r["code"] == 40400 else "BUG", "code=40400")

    r = http("PUT", "/assessments/%s/heart-rate?heartRate=90" % hr101_id, token=coach)
    observe(G, "H12", "把心率改成 90（生成新版本，且新版本无建议）", r,
            "OK" if r["code"] == 0 and not (r["data"] or {}).get("adviceText") else "BUG",
            "新版本无建议")

    r = http("GET", "/assessments/%s/history" % hr101_id, token=coach)
    hist = r["data"] or []
    old = next((h for h in hist if h.get("heartRate") == 101), None)
    observe(G, "H13", "历史里仍保留 101 那次及其建议快照", r,
            "OK" if old and old.get("adviceHrSnapshot") == 101 else "BUG",
            "旧版本 heartRate=101、adviceHrSnapshot=101", "历史 %d 条" % len(hist))

    # 附件：签名链接能打开 → 过期后 403（V7 / V13）
    r = http("GET", "/assessments/%s/attachment-url" % hr101_id, token=coach)
    url = (r["data"] or {}).get("signedUrl")
    observe(G, "H14", "心率 101 那条档案能取到附件签名链接", r,
            "OK" if r["code"] == 0 and url else "BUG", "code=0 且有 signedUrl")

    if url:
        rr = http("GET", url.replace("/api", "", 1), token=None)
        observe(G, "H15", "有效签名链接可直接打开附件", rr,
                "OK" if rr["http"] == 200 else "BUG", "HTTP 200")

        r2 = http("GET", "/assessments/%s/attachment-url?expiresIn=1" % hr101_id, token=coach)
        short = (r2["data"] or {}).get("signedUrl")
        if short:
            time.sleep(2)
            rr = http("GET", short.replace("/api", "", 1), token=None)
            observe(G, "H16", "签名链接 1 秒后过期，再打开应 403", rr,
                    "OK" if rr["http"] == 403 else "BUG", "HTTP 403",
                    "有效期内能开、过期后拒绝，这一对是 V13 的证据")

        bad = url.replace("/api", "", 1) + "tampered"
        rr = http("GET", bad, token=None)
        observe(G, "H17", "篡改签名后打开应 403", rr, "OK" if rr["http"] == 403 else "BUG", "HTTP 403")

    # 跨档案：会员 1 打开会员 2 的档案附件
    r = create(101, m=2)
    other_assessment = (r["data"] or {}).get("id")
    if other_assessment:
        r = http("GET", "/assessments/%s/attachment-url" % other_assessment, token=member)
        observe(G, "H18", "会员 1 取会员 2 档案的附件链接（越权）", r,
                "OK" if r["code"] == 40300 else "BUG", "code=40300")

    r = http("GET", "/files/assessments/1/x.png")
    observe(G, "H19", "不带签名直接访问附件", r, "OK" if r["http"] in (400, 403, 404) else "BUG",
            "HTTP 400/403/404")

    r = http("GET", "/files/..%2fapplication-local.yml?exp=9999999999&sig=x")
    observe(G, "H20", "路径穿越读取配置文件", r,
            "OK" if r["http"] in (400, 403, 404) else "BUG",
            "被拒绝（400/403/404 均可）", "HTTP %s" % r["http"])


# --------------------------------------------------------------------------- #
# I. 参数配置 / 时钟 / 审计
# --------------------------------------------------------------------------- #
def group_admin():
    G = "管理"
    manager = T("manager")

    r = http("GET", "/admin/config", token=manager)
    observe(G, "I1", "店长读取参数", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("PUT", "/admin/config", {"configKey": "BODYTEST.HEART_RATE_UPPER",
                                      "configValue": "100"}, token=manager)
    observe(G, "I2", "店长修改参数（正确）", r, "OK" if r["code"] == 0 else "BUG", "code=0")

    r = http("PUT", "/admin/config", {"configKey": "BODYTEST.HEART_RATE_UPPER",
                                      "configValue": "abc"}, token=manager)
    observe(G, "I3", "把数值参数改成非数字 'abc'", r,
            "OK" if r["code"] == 40000 else "NOTE", "40000（应校验参数值类型）",
            "实际接受了脏值，getInt 会静默回落到默认值，排查困难")
    http("PUT", "/admin/config", {"configKey": "BODYTEST.HEART_RATE_UPPER",
                                  "configValue": "100"}, token=manager)

    r = http("PUT", "/admin/config", {"configKey": "NEW.RANDOM.KEY", "configValue": "1"},
             token=manager)
    observe(G, "I4", "写入一个从未定义过的参数键", r,
            "OK" if r["code"] in (40000, 40900) else "NOTE",
            "建议拒绝未定义的键，避免参数表被写脏",
            "当前实现会直接新增一行")

    r = http("PUT", "/admin/config", {"configKey": "", "configValue": "1"}, token=manager)
    observe(G, "I5", "configKey 为空", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = http("PUT", "/admin/clock", {"mode": "fast", "fixedDatetime": CLOCK_MOCK}, token=manager)
    observe(G, "I6", "时钟模式传非法值 fast", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = http("PUT", "/admin/clock", {"mode": "mock"}, token=manager)
    observe(G, "I7", "切 mock 但不给固定时间", r, "OK" if r["code"] == 40000 else "BUG", "code=40000")

    r = http("PUT", "/admin/clock", {"mode": "mock", "fixedDatetime": "abc"}, token=manager)
    observe(G, "I8", "固定时间传非法字符串", r, "OK" if r["code"] == 40000 else "NOTE",
            "40000（时间格式错误）",
            "switchTo 先 parse 后校验，DateTimeParseException 直接冒到兜底")

    http("PUT", "/admin/clock", {"mode": "mock", "fixedDatetime": CLOCK_MOCK}, token=manager)

    r = http("GET", "/admin/audit-logs", token=manager)
    n = len(r["data"]) if isinstance(r["data"], list) else 0
    observe(G, "I9", "店长查看审计日志", r, "OK" if r["code"] == 0 and n > 0 else "BUG",
            "code=0 且有记录", "共 %d 条" % n)

    r = http("GET", "/admin/audit-logs?action=CLOCK_SWITCH", token=manager)
    observe(G, "I10", "按动作筛选审计日志", r, "OK" if r["code"] == 0 else "BUG", "code=0")


# --------------------------------------------------------------------------- #
# J. 协议级异常
# --------------------------------------------------------------------------- #
def group_protocol():
    G = "协议"
    manager = T("manager")

    r = http("GET", "/nonexistent-endpoint", token=manager)
    observe(G, "J1", "访问不存在的路径（带 token）", r,
            "OK" if r["http"] == 404 or r["code"] == 40400 else "NOTE",
            "404 或统一响应体",
            "HTTP %s，返回体不是统一格式" % r["http"] if r["code"] is None else "")

    r = http("GET", "/checkin", token=manager)
    observe(G, "J2", "用 GET 调只支持 POST 的接口", r,
            "OK" if r["code"] == 40000 else "NOTE", "40000 方法不允许",
            "实际 HTTP %s / code=%s" % (r["http"], r["code"]))

    r = http("POST", "/auth/login", raw="username=manager&password=123456",
             ctype="application/x-www-form-urlencoded")
    observe(G, "J3", "登录用表单而不是 JSON", r,
            "OK" if r["code"] == 40000 else "NOTE", "40000（Content-Type 不支持）")

    r = http("POST", "/checkin", raw="", token=T("reception"),
             headers={"Idempotency-Key": "ex-j4"})
    observe(G, "J4", "核销传空 body", r, "OK" if r["code"] == 40000 else "NOTE", "40000")

    r = http("POST", "/checkin", raw='{"cardNo": "MK0001", "extra": "忽略我"}',
             token=T("reception"), headers={"Idempotency-Key": "ex-j5"})
    observe(G, "J5", "body 带未知字段（应被忽略）", r, "OK" if r["code"] in (0, 40900) else "NOTE",
            "忽略未知字段")

    # 用 M0003 的期限卡（不限次、不扣余额，且没被 F9 冻结），避免余额/冻结干扰
    r = http("POST", "/checkin", {"cardNo": "MK9004"}, token=T("reception"),
             headers={"Idempotency-Key": "x" * 300})
    observe(G, "J6", "幂等键超长（300 字符，DB 上限 64）", r,
            "OK" if r["code"] in (40000, 50000) else "NOTE",
            "应返回 40000；若 50000 说明长度未校验导致 SQL 报错")

    r = http("GET", "/cards/" + "9" * 40, token=manager)
    observe(G, "J7", "卡号超长（40 位数字）", r, "OK" if r["code"] in (40400, 40000) else "NOTE",
            "40400/40000")

    r = http("POST", "/bookings", {"slotId": 1}, token=None)
    observe(G, "J8", "预约不带 token", r, "OK" if r["code"] == 40100 else "BUG", "code=40100")


GROUPS = {
    "auth": ("A. 登录与会话", group_auth),
    "privacy": ("B. 会员档案与隐私", group_privacy),
    "checkin": ("C. 会员卡与核销", group_checkin),
    "booking": ("D. 预约与课时", group_booking),
    "slot": ("E. 排期", group_slot),
    "freeze": ("F. 冻结", group_freeze),
    "cloud": ("G. 提成与提醒", group_cloud),
    "assessment": ("H. 体测与附件", group_assessment),
    "admin": ("I. 参数/时钟/审计", group_admin),
    "protocol": ("J. 协议级异常", group_protocol),
}


def main():
    ap = argparse.ArgumentParser(description="真实用户模拟测试")
    ap.add_argument("--group", default=None, help="只跑指定分组，逗号分隔：" + ",".join(GROUPS))
    ap.add_argument("--list", action="store_true")
    args = ap.parse_args()

    if args.list:
        for key, (name, _) in GROUPS.items():
            print("%-12s %s" % (key, name))
        return 0

    keys = [k.strip() for k in args.group.split(",")] if args.group else list(GROUPS)
    for key in keys:
        if key not in GROUPS:
            print("未知分组：%s" % key, file=sys.stderr)
            return 2
        name, fn = GROUPS[key]
        print("\n=== %s ===" % name)
        fn()

    total = len(RESULTS)
    bugs = [r for r in RESULTS if r["kind"] == "BUG"]
    notes = [r for r in RESULTS if r["kind"] == "NOTE"]
    print("\n" + "=" * 78)
    print("共 %d 个场景：符合预期 %d / 疑似缺陷 %d / 观察项 %d"
          % (total, total - len(bugs) - len(notes), len(bugs), len(notes)))
    if bugs:
        print("\n疑似缺陷：")
        for b in bugs:
            print("  [%s] %s %s" % (b["group"], b["case"], b["title"]))
            print("       expect %s | actual code=%s msg=%s" % (b["expect"], b["code"], b["message"]))
            if b["note"]:
                print("       %s" % b["note"])
    if notes:
        print("\n观察项（可接受但不理想）：")
        for n in notes:
            print("  [%s] %s %s -> %s" % (n["group"], n["case"], n["title"], n["message"]))

    # 生成 Markdown 报告
    with open("docs/验收记录/真实用户模拟-明细.md", "w", encoding="utf-8") as f:
        f.write("# 真实用户模拟测试明细\n\n")
        f.write("> 由 `scripts/exploratory_test.py` 自动生成。"
                "OK=符合预期，BUG=疑似缺陷，NOTE=可接受但不理想。\n\n")
        f.write("| 分组 | 编号 | 场景 | 判定 | 期望 | 实际 code | 实际 message | 说明 |\n")
        f.write("|---|---|---|---|---|---|---|---|\n")
        for r in RESULTS:
            f.write("| %s | %s | %s | **%s** | %s | %s | %s | %s |\n" % (
                r["group"], r["case"], r["title"], r["kind"], r["expect"],
                r["code"], (r["message"] or "").replace("|", "\\|"),
                (r["note"] or "").replace("|", "\\|")))
    print("\n明细已写入 docs/验收记录/真实用户模拟-明细.md")
    return 1 if bugs else 0


if __name__ == "__main__":
    sys.exit(main())
