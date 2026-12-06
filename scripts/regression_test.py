#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""补漏测试：接口契约冒烟 / IDOR 越权扫描 / 并发 / 边界值。

补的是前面没覆盖的四类风险：
  1. contract  —— 前端 api/*.js 里出现的 38 个接口，逐个用真后端调一遍，
                  确认没有 404/50000（这类问题只会在真机点页面时才暴露）。
  2. idor      —— 用会员身份遍历带资源 id 的接口，确认处处 403 或只返回本人数据。
  3. concurrency —— 多线程同时核销/同时预约，验证乐观锁与唯一键是否真的挡住重复。
  4. boundary  —— 金额四舍五入、到期日当天可用/次日失效、次卡最后 1 次、余额恰好够/差 1 分。

前置：demo_reset + seed（干净演示态），后端 mock 时钟 2026-12-01T09:00:00。
边界用例需要改数据库，脚本会自己读 application-local.yml 里的 MySQL 密码并执行 UPDATE。

用法：
    python scripts/regression_test.py
    python scripts/regression_test.py --group contract,idor
    python scripts/regression_test.py --list
"""

from __future__ import annotations

import argparse
import io
import json
import os
import re
import subprocess
import sys
import tempfile
import threading
import time
import urllib.error
import urllib.request

BASE = "http://localhost:8080/api"
PWD = "123456"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MYSQL_EXE = r"C:\Users\Lenovo\mysql-8.0.28-winx64\bin\mysql.exe"
MYSQL_INI = r"C:\Users\Lenovo\mysql-my.ini"
TZ = "2026-12-01"          # mock 时钟的日期
TODAY = "2026-12-01"

TOKENS: dict[str, str] = {}
RESULTS: list[dict] = []


# --------------------------------------------------------------------------- #
# HTTP / 登录
# --------------------------------------------------------------------------- #
def http(method, path, body=None, token=None, headers=None, form=None, file=None, raw=None):
    url = BASE + path
    data = None
    hdrs = dict(headers or {})
    if form is not None or file is not None:
        boundary = "----rt" + str(int(time.time() * 1000000))
        chunks = []
        for k, v in (form or {}).items():
            chunks.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"\r\n\r\n%s\r\n"
                           % (boundary, k, v)).encode())
        if file is not None:
            fname, fbytes = file
            chunks.append(("--%s\r\nContent-Disposition: form-data; name=\"file\"; "
                           "filename=\"%s\"\r\nContent-Type: image/png\r\n\r\n" % (boundary, fname)).encode())
            chunks.append(fbytes)
            chunks.append(b"\r\n")
        chunks.append(("--%s--\r\n" % boundary).encode())
        data = b"".join(chunks)
        hdrs["Content-Type"] = "multipart/form-data; boundary=" + boundary
    elif raw is not None:
        data = raw.encode() if isinstance(raw, str) else raw
        hdrs.setdefault("Content-Type", "application/json")
    elif body is not None:
        data = json.dumps(body, ensure_ascii=False).encode()
        hdrs.setdefault("Content-Type", "application/json; charset=utf-8")
    if token:
        hdrs["Authorization"] = "Bearer " + token
    req = urllib.request.Request(url, data=data, method=method.upper())
    for k, v in hdrs.items():
        req.add_header(k, str(v))
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            text = r.read().decode("utf-8", "replace")
            status, ctype = r.status, r.headers.get("Content-Type", "")
    except urllib.error.HTTPError as e:
        text = (e.read() or b"").decode("utf-8", "replace")
        status, ctype = e.code, (e.headers.get("Content-Type", "") if e.headers else "")
    except urllib.error.URLError as e:
        raise SystemExit("连不上后端：%s" % e.reason)
    try:
        payload = json.loads(text)
    except json.JSONDecodeError:
        payload = None
    return {
        "http": status, "ctype": ctype, "text": text,
        "body": payload,
        "code": payload.get("code") if isinstance(payload, dict) else None,
        "message": payload.get("message") if isinstance(payload, dict) else None,
        "data": payload.get("data") if isinstance(payload, dict) else None,
    }


def login(role):
    if role not in TOKENS:
        r = http("POST", "/auth/login", {"username": role, "password": PWD})
        TOKENS[role] = (r["data"] or {}).get("token") if isinstance(r["data"], dict) else None
    return TOKENS[role]


def T(role):
    return login(role)


# --------------------------------------------------------------------------- #
# MySQL（只用于边界用例的数据准备）
# --------------------------------------------------------------------------- #
def parse_db_password():
    p = os.path.join(ROOT, "backend", "src", "main", "resources", "application-local.yml")
    try:
        txt = io.open(p, encoding="utf-8").read()
        m = re.search(r'password\s*:\s*"([^"]+)"', txt)
        if m:
            return m.group(1)
    except OSError:
        pass
    return os.environ.get("GYM_DB_PASSWORD", "")


def sql(statement: str) -> str:
    """执行一条 SQL（走临时 cnf 传密码，避免出现在命令行里）。"""
    pw = parse_db_password()
    fd, cnf = tempfile.mkstemp(suffix=".cnf")
    os.close(fd)
    try:
        io.open(cnf, "w", encoding="ascii").write(
            "[client]\nuser=root\npassword=%s\ndefault-character-set=utf8mb4\n" % pw)
        r = subprocess.run(
            [MYSQL_EXE, "--defaults-extra-file=" + cnf, "-N", "-B", "-e", statement],
            capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=30)
        if r.returncode != 0:
            raise SystemExit("SQL 执行失败：%s\n%s" % (statement, r.stderr))
        return (r.stdout or "").strip()
    finally:
        os.remove(cnf)


def card_id(card_no: str) -> int:
    out = sql("SELECT id FROM gym.member_card WHERE card_no='%s' LIMIT 1;" % card_no)
    return int(out.splitlines()[0]) if out else 0


# --------------------------------------------------------------------------- #
# 记录
# --------------------------------------------------------------------------- #
def record(group, cid, title, ok, detail, expect=""):
    RESULTS.append({"group": group, "case": cid, "title": title,
                    "ok": bool(ok), "detail": detail, "expect": expect})
    tag = "[PASS]" if ok else "[FAIL]"
    print("%s %-12s %s" % (tag, cid, title))
    print("        期望: %s" % expect)
    print("        实际: %s" % detail)


# --------------------------------------------------------------------------- #
# 1. 前端接口契约冒烟（38 个）
# --------------------------------------------------------------------------- #
def group_contract():
    G = "contract"
    mgr, rec, coach, mem = T("manager"), T("reception"), T("coach"), T("member")
    checks = []

    def ck(cid, title, obs, expect_code=0, allow=()):
        ok = obs["code"] in set(allow) | {expect_code}
        detail = "http=%s code=%s msg=%s" % (obs["http"], obs["code"], (obs["message"] or "")[:40])
        record(G, cid, title, ok, detail, "code=%s" % expect_code)

    # --- 只读接口（页面加载就会调） ---
    ck("C-01", "GET /auth/me", http("GET", "/auth/me", token=mgr))
    ck("C-02", "GET /health", http("GET", "/health"))
    ck("C-03", "GET /admin/clock", http("GET", "/admin/clock", token=mgr))
    ck("C-04", "GET /admin/config", http("GET", "/admin/config", token=mgr))
    ck("C-05", "GET /admin/audit-logs", http("GET", "/admin/audit-logs", token=mgr))
    ck("C-06", "GET /members", http("GET", "/members", token=rec))
    ck("C-07", "GET /members/{id}", http("GET", "/members/1", token=rec))
    ck("C-08", "GET /cards/types", http("GET", "/cards/types", token=rec))
    ck("C-09", "GET /cards?memberId=", http("GET", "/cards?memberId=1", token=rec))
    ck("C-10", "GET /cards/{cardNo}", http("GET", "/cards/MK0001", token=rec))
    ck("C-11", "GET /slots", http("GET", "/slots", token=mem))
    ck("C-12", "GET /bookings", http("GET", "/bookings", token=mem))
    ck("C-13", "GET /credits", http("GET", "/credits", token=mem))
    ck("C-14", "GET /credits/ledger", http("GET", "/credits/ledger", token=mem))
    ck("C-15", "GET /checkin/records", http("GET", "/checkin/records", token=rec))
    ck("C-16", "GET /freezes", http("GET", "/freezes?memberCardId=1", token=mem))
    ck("C-17", "GET /assessments（本人）", http("GET", "/assessments", token=mem))
    ck("C-18", "GET /reminders", http("GET", "/reminders", token=mem))
    ck("C-19", "GET /commissions/preview", http("GET", "/commissions/preview?coachId=2&period=2026-12", token=mgr))

    # --- 写接口（页面按钮会调） ---
    r = http("POST", "/members", {"memberNo": "RT9001", "name": "补漏测试会员"}, token=rec)
    ck("C-20", "POST /members", r)
    member_id = (r["data"] or {}).get("id")

    r = http("POST", "/cards", {"memberId": member_id or 1, "cardTypeId": 2}, token=rec)
    ck("C-21", "POST /cards（30 次卡）", r)
    new_card = (r["data"] or {}).get("cardNo")

    ck("C-22", "POST /checkin（MK0001）",
       http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec,
            headers={"Idempotency-Key": "rt-001"}))

    r = http("POST", "/bookings", {"slotId": 3}, token=mem)
    ck("C-23", "POST /bookings", r)
    booking_id = (r["data"] or {}).get("id")
    ck("C-24", "POST /bookings/{id}/cancel",
       http("POST", "/bookings/%s/cancel" % booking_id, {}, token=mem))

    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-25 09:00:00",
                                "endAt": "2026-12-25 10:00:00"}, token=coach)
    ck("C-25", "POST /slots", r)
    slot_id = (r["data"] or {}).get("id")
    ck("C-26", "DELETE /slots/{id}", http("DELETE", "/slots/%s" % slot_id, token=coach))

    ck("C-27", "POST /freezes", http("POST", "/freezes", {"memberCardId": card_id("MK0001"),
                                                          "startDate": "2026-12-05",
                                                          "endDate": "2026-12-06"}, token=mem))

    r = http("POST", "/assessments", token=coach,
             form={"memberId": "1", "heartRate": "101"}, file=("t.png", b"\x89PNG\r\n\x1a\n" + b"0" * 32))
    ck("C-28", "POST /assessments（multipart）", r)
    aid = (r["data"] or {}).get("id")
    ck("C-29", "GET /assessments/{id}", http("GET", "/assessments/%s" % aid, token=coach))
    ck("C-30", "GET /assessments/{id}/history", http("GET", "/assessments/%s/history" % aid, token=coach))
    ck("C-31", "GET /assessments/{id}/attachment-url",
       http("GET", "/assessments/%s/attachment-url" % aid, token=coach))
    ck("C-32", "PUT /assessments/{id}/heart-rate",
       http("PUT", "/assessments/%s/heart-rate?heartRate=90" % aid, token=coach))

    ck("C-33", "PUT /admin/config", http("PUT", "/admin/config",
                                         {"configKey": "BODYTEST.HEART_RATE_UPPER", "configValue": "100"}, token=mgr))
    ck("C-34", "PUT /admin/clock", http("PUT", "/admin/clock",
                                        {"mode": "mock", "fixedDatetime": "2026-12-01T09:00:00"}, token=mgr))
    r = http("GET", "/commissions/export?coachId=2&period=2026-12", token=mgr)
    record(G, "C-35", "GET /commissions/export（CSV）",
           r["http"] == 200 and "csv" in (r["ctype"] or "").lower(),
           "http=%s ctype=%s" % (r["http"], r["ctype"]), "HTTP 200 + text/csv")
    r = http("POST", "/reminders/run", {}, token=mgr)
    allow = {0, 50002}
    record(G, "C-36", "POST /reminders/run", r["code"] in allow,
           "code=%s msg=%s" % (r["code"], (r["message"] or "")[:60]),
           "0（已配 AK/SK）或 50002（未配，环境未就绪）")
    r = http("GET", "/reminders", token=mgr)
    rid = (r["data"][0]["id"] if isinstance(r["data"], list) and r["data"] else None)
    if rid:
        ck("C-37", "PUT /reminders/{id}/handled",
           http("PUT", "/reminders/%s/handled" % rid, {}, token=rec))
    else:
        record(G, "C-37", "PUT /reminders/{id}/handled", True,
               "没有提醒数据（AK/SK 未配置时正常），跳过", "有提醒数据时执行")


# --------------------------------------------------------------------------- #
# 2. IDOR 越权扫描
# --------------------------------------------------------------------------- #
def group_idor():
    G = "idor"
    mem, rec, coach = T("member"), T("reception"), T("coach")

    # 准备：会员 2 原本没有课时（seed 只给会员 1 发 10 节），先发 5 节，
    # 否则"替会员 2 建预约"会因课时不足失败，后面的越权用例就测不到了
    http("POST", "/credits/grant", {"memberId": 2, "count": 5, "remark": "越权用例准备"},
         token=T("manager"))

    # 准备：给会员 2 建一条体测档案
    r = http("POST", "/assessments", token=coach, form={"memberId": "2", "heartRate": "88"})
    other_aid = (r["data"] or {}).get("id")
    # 准备：会员 2 的预约
    r = http("POST", "/bookings", {"slotId": 4, "memberId": 2}, token=rec)
    other_bid = (r["data"] or {}).get("id")
    # 准备：会员 2 的卡
    c2 = sql("SELECT id FROM gym.member_card WHERE member_id=2 LIMIT 1;")

    def forgery(cid, title, obs, expect):
        ok = obs["code"] == 40300
        if expect == "self_only":
            ok = obs["code"] == 0
        record(G, cid, title, ok, "code=%s msg=%s" % (obs["code"], (obs["message"] or "")[:40]),
               "40300" if expect == "403" else "code=0 且只有本人数据")

    forgery("I-01", "会员读他人档案 GET /members/2", http("GET", "/members/2", token=mem), "403")
    r = http("GET", "/cards?memberId=2", token=mem)
    rows = r["data"] if isinstance(r["data"], list) else []
    record(G, "I-02", "会员传 memberId=2 查卡",
           r["code"] == 0 and all(c.get("memberId") == 1 for c in rows),
           "code=%s 条数=%s" % (r["code"], len(rows)), "code=0 且只返回本人卡")
    r = http("GET", "/credits?memberId=2", token=mem)
    record(G, "I-03", "会员传 memberId=2 查课时", r["code"] == 0 and (r["data"] or {}).get("memberId") == 1,
           "code=%s memberId=%s" % (r["code"], (r["data"] or {}).get("memberId")), "code=0 且 memberId=本人")
    r = http("GET", "/bookings?memberId=2", token=mem)
    rows = r["data"] if isinstance(r["data"], list) else []
    record(G, "I-04", "会员传 memberId=2 查预约", r["code"] == 0 and all(b.get("memberId") == 1 for b in rows),
           "code=%s 条数=%s" % (r["code"], len(rows)), "code=0 且全是本人")
    r = http("GET", "/assessments?memberId=2", token=mem)
    rows = r["data"] if isinstance(r["data"], list) else []
    record(G, "I-05", "会员传 memberId=2 查体测", r["code"] == 0 and all(a.get("memberId") == 1 for a in rows),
           "code=%s 条数=%s" % (r["code"], len(rows)), "code=0 且全是本人")

    if other_aid:
        forgery("I-06", "会员读他人体测详情", http("GET", "/assessments/%s" % other_aid, token=mem), "403")
        forgery("I-07", "会员读他人体测历史", http("GET", "/assessments/%s/history" % other_aid, token=mem), "403")
        forgery("I-08", "会员取他人附件链接",
                http("GET", "/assessments/%s/attachment-url" % other_aid, token=mem), "403")
    if other_bid:
        forgery("I-09", "会员取消他人预约",
                http("POST", "/bookings/%s/cancel" % other_bid, {}, token=mem), "403")
    if c2:
        forgery("I-10", "会员给他人卡申请冻结",
                http("POST", "/freezes", {"memberCardId": int(c2), "startDate": "2026-12-08",
                                          "endDate": "2026-12-09"}, token=mem), "403")
    r = http("GET", "/freezes?memberCardId=%s" % (c2 or 1), token=mem)
    record(G, "I-11", "会员查他人卡的冻结历史", r["code"] == 40300,
           "code=%s msg=%s" % (r["code"], (r["message"] or "")[:40]), "40300")
    forgery("I-12", "会员调审计日志", http("GET", "/admin/audit-logs", token=mem), "403")
    forgery("I-13", "会员调工资预览", http("GET", "/commissions/preview?coachId=2", token=mem), "403")
    forgery("I-14", "教练确认他人课程（回归）",
            http("POST", "/bookings/%s/complete" % (other_bid or 1), {}, token=coach), "403")


# --------------------------------------------------------------------------- #
# 3. 并发
# --------------------------------------------------------------------------- #
def group_concurrency():
    G = "concurrency"
    rec, mem = T("reception"), T("member")

    def run_threads(fn, n=2):
        barrier = threading.Barrier(n)
        out = [None] * n

        def wrap(i):
            barrier.wait()
            try:
                out[i] = fn(i)
            except Exception as e:  # noqa: BLE001
                out[i] = {"code": "EXC", "message": str(e)}
        ts = [threading.Thread(target=wrap, args=(i,)) for i in range(n)]
        for t in ts: t.start()
        for t in ts: t.join()
        return out

    # 3.1 同卡同幂等键并发 → 只能有 1 条流水
    before = sql("SELECT COUNT(*) FROM gym.checkin_record WHERE idempotency_key='rt-race-1';")
    key = "rt-race-1"
    outs = run_threads(lambda i: http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec,
                                      headers={"Idempotency-Key": key}))
    after = int(sql("SELECT COUNT(*) FROM gym.checkin_record WHERE idempotency_key='rt-race-1';"))
    codes = [o["code"] for o in outs]
    record(G, "K-01", "同卡同幂等键并发 2 次核销",
           after == 1, "两次返回 code=%s，库中该 key 流水=%d 条" % (codes, after),
           "流水恰好 1 条（第二次 duplicated=true 或 40900）")

    # 3.2 次卡剩 1 次，两个不同 key 并发 → 只能成功 1 次
    sql("UPDATE gym.member_card SET remain_times=1, version=0 WHERE card_no='MK0001';")
    sql("UPDATE gym.member_card SET category='COUNT' WHERE card_no='MK0001';")
    outs = run_threads(lambda i: http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec,
                                      headers={"Idempotency-Key": "rt-race-2-%d" % i}))
    left = sql("SELECT remain_times FROM gym.member_card WHERE card_no='MK0001';")
    ok_cnt = sum(1 for o in outs if o["code"] == 0)
    record(G, "K-02", "次卡只剩 1 次时并发核销 2 次",
           ok_cnt == 1 and left == "0",
           "成功 %d 次，剩余次数=%s，code=%s" % (ok_cnt, left, [o["code"] for o in outs]),
           "只成功 1 次，剩余 0（乐观锁挡住另一次）")
    # 复原
    sql("UPDATE gym.member_card SET category='VALUE', remain_times=NULL, balance=1000.00, version=0 "
        "WHERE card_no='MK0001';")

    # 3.3 容量 1 的时段，两个会员并发预约 → 只能成功 1 次
    r = http("POST", "/slots", {"coachId": 2, "startAt": "2026-12-26 09:00:00",
                                "endAt": "2026-12-26 10:00:00", "capacity": 1}, token=T("coach"))
    sid = (r["data"] or {}).get("id")
    if sid:
        outs = run_threads(lambda i: http("POST", "/bookings", {"slotId": sid}, token=mem))
        booked = sql("SELECT booked FROM gym.coach_slot WHERE id=%d;" % sid)
        ok_cnt = sum(1 for o in outs if o["code"] == 0)
        record(G, "K-03", "容量 1 的时段并发预约 2 次",
               ok_cnt == 1 and booked == "1",
               "成功 %d 次，booked=%s，code=%s" % (ok_cnt, booked, [o["code"] for o in outs]),
               "只成功 1 次，booked=1")


# --------------------------------------------------------------------------- #
# 4. 边界值
# --------------------------------------------------------------------------- #
def group_boundary():
    G = "boundary"
    rec = T("reception")

    # 4.1 金额四舍五入：99.99 × 0.85 = 84.9915 → 84.99
    sql("UPDATE gym.member_card SET category='VALUE', balance=1000.00, discount_rate=0.85, "
        "single_price=99.99, remain_times=NULL, version=0 WHERE card_no='MK0001';")
    r = http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec, headers={"Idempotency-Key": "rt-b-1"})
    amt = (r["data"] or {}).get("consumeAmount")
    record(G, "B-01", "折扣四舍五入 99.99×0.85", r["code"] == 0 and abs(float(amt) - 84.99) < 0.001,
           "扣款=%s" % amt, "84.99（HALF_UP 到分）")

    # 4.2 余额恰好够
    sql("UPDATE gym.member_card SET balance=84.99, version=0 WHERE card_no='MK0001';")
    r = http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec, headers={"Idempotency-Key": "rt-b-2"})
    bal = (r["data"] or {}).get("balance")
    ok_bal = bal is not None and abs(float(bal)) < 0.001   # 注意 0.0 是假值，别用 `bal or -1`
    record(G, "B-02", "余额恰好等于一次消费", r["code"] == 0 and ok_bal,
           "code=%s 余额=%s" % (r["code"], bal), "code=0 且余额归零")

    # 4.3 差 1 分
    sql("UPDATE gym.member_card SET balance=84.98, version=0 WHERE card_no='MK0001';")
    r = http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec, headers={"Idempotency-Key": "rt-b-3"})
    record(G, "B-03", "余额差 1 分被拒", r["code"] == 40900,
           "code=%s msg=%s" % (r["code"], (r["message"] or "")[:40]), "40900 余额不足")

    # 4.4 到期日当天仍可用（今天 2026-12-01）
    sql("UPDATE gym.member_card SET category='PERIOD', balance=NULL, expire_date='2026-12-01', "
        "version=0 WHERE card_no='MK0001';")
    r = http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec, headers={"Idempotency-Key": "rt-b-4"})
    record(G, "B-04", "到期日当天仍放行", r["code"] == 0,
           "code=%s msg=%s" % (r["code"], (r["message"] or "")[:40]), "code=0（当天可用，次日失效）")

    # 4.5 昨天到期 → 拒绝
    sql("UPDATE gym.member_card SET expire_date='2026-11-30', version=0 WHERE card_no='MK0001';")
    r = http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec, headers={"Idempotency-Key": "rt-b-5"})
    record(G, "B-05", "已过期一天被拒", r["code"] == 40900,
           "code=%s msg=%s" % (r["code"], (r["message"] or "")[:40]), "40900 会籍已到期")

    # 4.6 次卡最后 1 次：核销后变 0，再核销拒绝
    sql("UPDATE gym.member_card SET category='COUNT', remain_times=1, expire_date='2026-12-31', "
        "version=0 WHERE card_no='MK0001';")
    r1 = http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec, headers={"Idempotency-Key": "rt-b-6a"})
    remain = sql("SELECT remain_times FROM gym.member_card WHERE card_no='MK0001';")
    r2 = http("POST", "/checkin", {"cardNo": "MK0001"}, token=rec, headers={"Idempotency-Key": "rt-b-6b"})
    record(G, "B-06", "次卡最后 1 次用尽后拒绝",
           r1["code"] == 0 and remain == "0" and r2["code"] == 40900,
           "第一次 code=%s 剩余=%s，第二次 code=%s" % (r1["code"], remain, r2["code"]),
           "第一次成功、剩余 0、第二次 40900")

    # 4.7 跨年冻结：12-31 起 10 天 → 到期日 +10
    sql("UPDATE gym.member_card SET category='VALUE', remain_times=NULL, balance=1000.00, "
        "discount_rate=0.80, single_price=100.00, expire_date='2026-12-31', "
        "original_expire_date='2026-12-31', status='ACTIVE', version=0 WHERE card_no='MK0001';")
    sql("DELETE FROM gym.freeze_request WHERE member_card_id=%d;" % card_id("MK0001"))
    r = http("POST", "/freezes", {"memberCardId": card_id("MK0001"),
                                  "startDate": "2026-12-31", "endDate": "2027-01-09"}, token=T("member"))
    d = r["data"] or {}
    record(G, "B-07", "跨年冻结 10 天（12-31 ~ 01-09）",
           r["code"] == 0 and d.get("days") == 10 and d.get("newExpireDate") == "2027-01-10",
           "days=%s old=%s new=%s" % (d.get("days"), d.get("oldExpireDate"), d.get("newExpireDate")),
           "days=10，newExpireDate=2027-01-10")

    # 4.8 体检心率边界 30 / 220 合法
    coach = T("coach")
    for hr, want in ((30, True), (220, True)):
        r = http("POST", "/assessments", token=coach, form={"memberId": "1", "heartRate": str(hr)})
        record(G, "B-08-%d" % hr, "心率边界 %d 合法" % hr, (r["code"] == 0) == want,
               "code=%s" % r["code"], "code=0")


GROUPS = {
    "contract": ("1. 前端 38 个接口契约冒烟", group_contract),
    "idor": ("2. IDOR 越权扫描", group_idor),
    "concurrency": ("3. 并发（乐观锁/唯一键）", group_concurrency),
    "boundary": ("4. 边界值（金额/日期/次数）", group_boundary),
}


def main():
    ap = argparse.ArgumentParser(description="补漏测试：契约/越权/并发/边界")
    ap.add_argument("--group", default=None, help="只跑指定分组：" + ",".join(GROUPS))
    ap.add_argument("--list", action="store_true")
    args = ap.parse_args()

    if args.list:
        for k, (name, _) in GROUPS.items():
            print("%-12s %s" % (k, name))
        return 0

    keys = [k.strip() for k in args.group.split(",")] if args.group else list(GROUPS)
    for k in keys:
        if k not in GROUPS:
            print("未知分组：%s" % k, file=sys.stderr)
            return 2
        name, fn = GROUPS[k]
        print("\n=== %s ===" % name)
        fn()

    total = len(RESULTS)
    fails = [r for r in RESULTS if not r["ok"]]
    print("\n" + "=" * 74)
    print("共 %d 项：通过 %d / 失败 %d" % (total, total - len(fails), len(fails)))
    for f in fails:
        print("  [%s] %s %s -> %s" % (f["group"], f["case"], f["title"], f["detail"]))

    out = os.path.join(ROOT, "docs", "验收记录", "补漏测试-明细.md")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    with io.open(out, "w", encoding="utf-8") as f:
        f.write("# 补漏测试明细（契约 / IDOR / 并发 / 边界）\n\n")
        f.write("> 由 `scripts/regression_test.py` 自动生成。\n\n")
        f.write("| 分组 | 编号 | 项目 | 判定 | 期望 | 实际 |\n|---|---|---|---|---|---|\n")
        for r in RESULTS:
            f.write("| %s | %s | %s | **%s** | %s | %s |\n" % (
                r["group"], r["case"], r["title"], "PASS" if r["ok"] else "FAIL",
                r["expect"].replace("|", "\\|"), r["detail"].replace("|", "\\|")))
    print("\n明细已写入 %s" % out)
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())
