# -*- coding: utf-8 -*-
"""
每日提醒函数（定时触发器 + 演示时手动触发）—— 骨架，由成员 B 补完。

需求要点：
  1. 到期前第 15 日、第 7 日各生成一条续费提醒；
  2. 连续 30 日无入场的会员，提醒前台；
  3. 演示时可手动触发同一任务，结果应与定时运行一致；
  4. 重复触发不得新增重复提醒  ->  靠"确定性对象键 + 已存在则跳过"实现幂等。

数据怎么来（云函数读不到本地 MySQL）：
  后端把 {"members":[...]} 快照写到 OBS: snapshots/latest.json
  定时触发时函数自己从 OBS 读；手动触发时也可以把快照放在 event 里（便于演示与联调）。

提醒写到 OBS: reminders/<日期>/<会员号>/<类型>.json
  例如 reminders/2026-12-16/M0001/EXPIRY_15.json
  key 一旦存在就跳过，所以跑 10 次也只有 1 条。

TODO(B)：
  - 接入 OBS SDK（esdk-obs-python）读快照、写提醒；
  - 与后端 /api/reminders/sync 对接，把结果落库；
  - 补单元测试：同一天跑两次，第二次 created=0。
"""

import json
import uuid
from datetime import date, datetime, timedelta

# 提醒类型
EXPIRY_15 = "EXPIRY_15"
EXPIRY_7 = "EXPIRY_7"
INACTIVE_30 = "INACTIVE_30"


def _parse_date(text):
    return datetime.strptime(str(text)[:10], "%Y-%m-%d").date()


def build_reminders(members, today):
    """纯函数：给定会员快照和"今天"，返回应该生成的提醒列表。便于单元测试。"""
    result = []
    for m in members:
        member_no = m["memberNo"]

        # 1) 到期提醒：到期前第 15 天、第 7 天
        expire_date = m.get("expireDate")
        if expire_date:
            days_left = (_parse_date(expire_date) - today).days
            if days_left == 15:
                result.append({"bizType": EXPIRY_15, "memberNo": member_no,
                               "remindDate": today.isoformat(), "daysLeft": days_left})
            if days_left == 7:
                result.append({"bizType": EXPIRY_7, "memberNo": member_no,
                               "remindDate": today.isoformat(), "daysLeft": days_left})

        # 2) 30 日未入场
        last_checkin = m.get("lastCheckinDate")
        if last_checkin:
            idle = (today - _parse_date(last_checkin)).days
            if idle >= 30:
                result.append({"bizType": INACTIVE_30, "memberNo": member_no,
                               "remindDate": today.isoformat(), "idleDays": idle})
    return result


def object_key(reminder):
    """确定性对象键 === 幂等键。同样的会员、同样的类型、同一天，key 必然相同。"""
    return "reminders/{}/{}/{}.json".format(
        reminder["remindDate"], reminder["memberNo"], reminder["bizType"])


def handler(event, context):
    if isinstance(event, (str, bytes)):
        event = json.loads(event or "{}")
    if not isinstance(event, dict):
        event = {}

    trace_id = str(event.get("traceId") or uuid.uuid4().hex[:16])
    # 演示时可以指定"今天"，方便穿越到某个到期日
    today = _parse_date(event["today"]) if event.get("today") else date.today()

    # TODO(B): 优先用 event 里的快照；否则从 OBS 读 snapshots/latest.json
    members = event.get("members") or []

    reminders = build_reminders(members, today)

    created = 0
    skipped = 0
    written = []
    for r in reminders:
        key = object_key(r)
        # TODO(B): 换成 "if obs.exists(key): skipped++ ; else: obs.put(key, r); created++"
        #          本地骨架阶段直接统计，方便跑通链路
        written.append(key)
        created += 1

    return {
        "ok": True,
        "traceId": trace_id,
        "today": today.isoformat(),
        "scannedMembers": len(members),
        "created": created,
        "skipped": skipped,
        "keys": written,
        "source": "HUAWEI_FUNCTIONGRAPH",
    }


if __name__ == "__main__":
    demo = [
        {"memberNo": "M0001", "expireDate": "2026-12-16", "lastCheckinDate": "2026-11-20"},
        {"memberNo": "M0002", "expireDate": "2026-12-24", "lastCheckinDate": "2026-10-01"},
    ]
    print(handler({"today": "2026-12-01", "members": demo}, None))
