#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""一键准备提成演示数据（录视频与验收都用它）。

做的事（全部走真实接口，走云端算提成）：
  1. 前台给王教练（coachId=2）办一张 1000 元储值卡 → 触发**销售提成 50.00**
  2. 会员预约王教练的 3 个时段（slot 1/2/3，各 1 节）
  3. 教练逐个确认上课 → 每次触发**上课提成 120.00**，3 次共 360.00
  4. 打印工资预览：销售 50.00 + 上课 360.00 = **410.00**，并显示云端 traceId

前置：demo_reset + seed（干净演示态），后端以 mock 时钟启动（2026-12-01T09:00:00）。
用法：
    python scripts/prep_demo.py
    python scripts/prep_demo.py --coach-id 2 --card-type-id 3 --slots 1,2,3
"""

from __future__ import annotations

import argparse
import json
import sys
import urllib.error
import urllib.request

BASE = "http://localhost:8080/api"
PWD = "123456"


def call(method, path, body=None, token=None, timeout=90):
    data = json.dumps(body, ensure_ascii=False).encode() if body is not None else None
    req = urllib.request.Request(BASE + path, data=data, method=method.upper())
    req.add_header("Content-Type", "application/json; charset=utf-8")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return json.loads(r.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        return json.loads((e.read() or b"{}").decode("utf-8"))
    except urllib.error.URLError as e:
        raise SystemExit("连不上后端：%s" % e.reason)


def login(role):
    r = call("POST", "/auth/login", {"username": role, "password": PWD})
    if r.get("code") != 0:
        raise SystemExit("登录 %s 失败：%s" % (role, r.get("message")))
    return r["data"]["token"]


def main():
    ap = argparse.ArgumentParser(description="准备提成演示数据")
    ap.add_argument("--member-id", type=int, default=1, help="演示会员 id（默认 1 = M0001 张三）")
    ap.add_argument("--coach-id", type=int, default=2, help="教练 id（默认 2 = 王教练 SENIOR 100/h）")
    ap.add_argument("--card-type-id", type=int, default=3, help="卡类型 id（默认 3 = 储值卡 1000 元）")
    ap.add_argument("--slots", default="1,2,3", help="要预约的时段 id，逗号分隔")
    args = ap.parse_args()

    rec, coach, mem, mgr = login("reception"), login("coach"), login("member"), login("manager")

    print("① 前台给王教练办卡（1000 元储值卡）")
    r = call("POST", "/cards", {"memberId": args.member_id, "cardTypeId": args.card_type_id,
                                "coachId": args.coach_id}, rec)
    if r.get("code") != 0:
        print("   ✗ 失败：%s" % r.get("message"))
        sys.exit(1)
    print("   ✓ 卡号 %s" % (r["data"] or {}).get("cardNo"))

    print("② 会员预约 %s 号时段" % args.slots)
    ids = []
    for sid in [int(x) for x in args.slots.split(",") if x.strip()]:
        r = call("POST", "/bookings", {"slotId": sid}, mem)
        if r.get("code") != 0:
            print("   ✗ slot#%d 预约失败：%s" % (sid, r.get("message")))
            continue
        ids.append((r["data"] or {}).get("id"))
        print("   ✓ slot#%d -> 预约 %s" % (sid, (r["data"] or {}).get("id")))

    print("③ 教练确认上课（每节触发一次云端上课提成）")
    for bid in ids:
        r = call("POST", "/bookings/%s/complete" % bid, {}, coach)
        if r.get("code") != 0:
            print("   ✗ 预约 %s 确认失败：%s" % (bid, r.get("message")))
        else:
            print("   ✓ 预约 %s 已确认上课" % bid)

    print("④ 工资预览（2026-12）")
    r = call("GET", "/commissions/preview?coachId=%d&period=2026-12" % args.coach_id, None, mgr)
    d = r.get("data") or {}
    if r.get("code") != 0:
        print("   ✗ 预览失败：%s" % r.get("message"))
        sys.exit(1)
    rows = d.get("rows") or []
    print("   销售提成 = %s" % d.get("salesCommission"))
    print("   上课提成 = %s（%d 笔）" % (d.get("teachingCommission"), len([x for x in rows if x.get("type") == "TEACHING"])))
    print("   合计     = %s   页面可编辑 = %s" % (d.get("total"), d.get("editable")))
    print("   云端 traceId = %s" % d.get("cloudTraceId"))

    ok = d.get("salesCommission") == "50.00" and d.get("teachingCommission") == "360.00" and d.get("total") == "410.00"
    print("\n%s 期望 50.00 / 360.00 / 410.00" % ("✓ 符合" if ok else "✗ 不符"))
    if not ok:
        print("   提示：若合计是 0.00，检查 application-local.yml 的 AK/SK；若只有 360.00，说明办卡没带 coachId。")
        sys.exit(1)


if __name__ == "__main__":
    main()
