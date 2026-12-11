# -*- coding: utf-8 -*-
"""
每日提醒函数（fn-reminder-daily）—— 定时触发 + 店长手动触发，同一入口、同一逻辑。

入参（v2）：
  {
    "today": "2026-12-01",
    "members": [
      {"memberNo": "M0001", "expireDate": "2026-12-16", "lastCheckinDate": "2026-11-20"}
    ],
    "existingKeys": ["reminders/2026-12-01/M0001/EXPIRY_15.json"],
    "traceId": "..."
  }

出参：
  {"ok": true, "today": "2026-12-01", "scannedMembers": 2,
   "created": 1, "skipped": 1,
   "keys": ["reminders/2026-12-01/M0001/EXPIRY_15.json"],
   "traceId": "...", "source": "HUAWEI_FUNCTIONGRAPH"}

幂等：existingKeys（后端传"库里已有的键"）+ 数据库唯一键兜底。

规则：到期前第 15 日、第 7 日各一条；连续 30 日无入场一条。
"""

import json
import os
import uuid
from datetime import date, datetime

EXPIRY_15 = "EXPIRY_15"
EXPIRY_7 = "EXPIRY_7"
INACTIVE_30 = "INACTIVE_30"


def _parse_date(text):
    return datetime.strptime(str(text)[:10], "%Y-%m-%d").date()


def build_reminders(members, today):
    result = []
    for m in members:
        member_no = m.get("memberNo")
        if not member_no:
            continue

        expire_date = m.get("expireDate")
        if expire_date:
            days_left = (_parse_date(expire_date) - today).days
            if days_left == 15:
                result.append({"bizType": EXPIRY_15, "memberNo": member_no,
                               "remindDate": today.isoformat(), "daysLeft": days_left,
                               "expireDate": expire_date})
            if days_left == 7:
                result.append({"bizType": EXPIRY_7, "memberNo": member_no,
                               "remindDate": today.isoformat(), "daysLeft": days_left,
                               "expireDate": expire_date})

        last_checkin = m.get("lastCheckinDate")
        if last_checkin:
            idle = (today - _parse_date(last_checkin)).days
            if idle >= 30:
                result.append({"bizType": INACTIVE_30, "memberNo": member_no,
                               "remindDate": today.isoformat(), "idleDays": idle})
    return result


def object_key(reminder):
    return "reminders/{}/{}/{}.json".format(
        reminder["remindDate"], reminder["memberNo"], reminder["bizType"])


def handler(event, context):
    if isinstance(event, (str, bytes)):
        event = json.loads(event or "{}")
    if not isinstance(event, dict):
        event = {}

    trace_id = str(event.get("traceId") or uuid.uuid4().hex[:16])
    today = _parse_date(event["today"]) if event.get("today") else date.today()
    members = event.get("members") or []
    existing = set(event.get("existingKeys") or [])

    reminders = build_reminders(members, today)

    created = 0
    skipped = 0
    keys = []
    for r in reminders:
        key = object_key(r)
        if key in existing:
            skipped += 1
            continue
        keys.append(key)
        created += 1

    return {
        "ok": True,
        "traceId": trace_id,
        "today": today.isoformat(),
        "scannedMembers": len(members),
        "created": created,
        "skipped": skipped,
        "keys": keys,
        "source": "HUAWEI_FUNCTIONGRAPH",
    }


if __name__ == "__main__":
    demo = [
        {"memberNo": "M0001", "expireDate": "2026-12-16", "lastCheckinDate": "2026-11-20"},
        {"memberNo": "M0002", "expireDate": "2026-12-08", "lastCheckinDate": "2026-10-01"},
    ]
    print(handler({"today": "2026-12-01", "members": demo}, None))
