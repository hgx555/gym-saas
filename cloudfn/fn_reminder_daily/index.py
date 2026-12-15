# -*- coding: utf-8 -*-
"""
每日提醒函数（fn-reminder-daily）—— FunctionGraph 定时触发 + 店长手动触发，同一入口、同一逻辑。

入参（v2，手动触发）：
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
   "dataSource": "EVENT", "traceId": "...", "source": "HUAWEI_FUNCTIONGRAPH"}

数据来源：
  1) 手动触发（后端 event 带 members）→ 直接使用 event.members；
  2) 定时触发（FunctionGraph TIMER，event 里没有 members）→ 通过环境变量 SNAPSHOT_URL 读取会员快照
     （后端每天 00:05 及每次手动触发时写入 OBS 的 snapshots/latest.json，链接为长期临时签名链接）。
     快照同时带 existingKeys（后端算好的幂等键），定时路径也据此跳过已生成的提醒。
     生成后通过环境变量 RESULT_URL（PUT 临时签名链接）写入 snapshots/reminder-result.json，
     由后端 08:10 读取落库；这样定时任务生成的提醒不再由后端重复计算。
     非 HTTP 函数通过 context.getUserData(...) 读取环境变量。

幂等：existingKeys（后端传"库里已有的键"）+ 数据库唯一键兜底。
规则：到期前第 15 日、第 7 日各一条；连续 30 日无入场一条。
"""

import json
import os
import urllib.request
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


def _snapshot_url(context):
    """非 HTTP 函数通过 context.getUserData 读取环境变量；兼容 os.environ 便于本地自测。"""
    if context is not None:
        try:
            url = context.getUserData("SNAPSHOT_URL")
            if url:
                return url
        except Exception:
            pass
    return os.environ.get("SNAPSHOT_URL")


def _load_snapshot(context):
    """定时触发路径：从后端写入 OBS 的会员快照（SNAPSHOT_URL 临时签名链接）读取数据。"""
    url = _snapshot_url(context)
    if not url:
        return None
    try:
        with urllib.request.urlopen(url, timeout=5) as resp:
            raw = resp.read()
        if isinstance(raw, bytes):
            raw = raw.decode("utf-8")
        snapshot = json.loads(raw)
        return snapshot if isinstance(snapshot, dict) else None
    except Exception:
        return None


def _result_url(context):
    """后端读取定时结果用的 PUT 临时签名链接（环境变量 RESULT_URL）。"""
    if context is not None:
        try:
            url = context.getUserData("RESULT_URL")
            if url:
                return url
        except Exception:
            pass
    return os.environ.get("RESULT_URL")


def _write_result(context, payload):
    """把定时触发生成的提醒结果写入 OBS，供后端读取落库。"""
    url = _result_url(context)
    if not url:
        return False, "RESULT_URL 未配置"
    try:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        req = urllib.request.Request(url, data=body, method="PUT",
                                     headers={"Content-Type": "application/json"})
        with urllib.request.urlopen(req, timeout=5) as resp:
            status = getattr(resp, "status", 200)
            return 200 <= status < 300, None
    except Exception as exc:
        return False, str(exc)


def handler(event, context):
    if isinstance(event, (str, bytes)):
        event = json.loads(event or "{}")
    if not isinstance(event, dict):
        event = {}

    trace_id = str(event.get("traceId") or uuid.uuid4().hex[:16])
    members = event.get("members") or []
    existing = set(event.get("existingKeys") or [])

    data_source = "EVENT" if members else None
    snapshot_today = None
    if not members:
        snapshot = _load_snapshot(context)
        if snapshot:
            members = snapshot.get("members") or []
            snapshot_today = snapshot.get("today")
            # 快照里带后端算好的 existingKeys（当天已有键 + 本轮 idle 期已提醒过的 INACTIVE_30），
            # 保证 FunctionGraph 定时路径也遵守“重复触发不新增 / 同一未入场期只提醒一次”。
            existing |= set(snapshot.get("existingKeys") or [])
            data_source = "OBS_SNAPSHOT" if members else None

    today = _parse_date(event["today"]) if event.get("today") else (
        _parse_date(snapshot_today) if snapshot_today else date.today())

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

    result = {
        "ok": True,
        "traceId": trace_id,
        "today": today.isoformat(),
        "scannedMembers": len(members),
        "created": created,
        "skipped": skipped,
        "keys": keys,
        "dataSource": data_source or "NONE",
        "source": "HUAWEI_FUNCTIONGRAPH",
    }
    if data_source == "OBS_SNAPSHOT":
        # 只有定时路径写结果对象；手动/后端路径由后端按响应中的 keys 直接落库。
        payload = {
            "today": today.isoformat(),
            "members": members,
            "keys": keys,
            "created": created,
            "skipped": skipped,
            "scannedMembers": len(members),
            "traceId": trace_id,
            "dataSource": data_source,
            "generatedAt": datetime.utcnow().isoformat(timespec="seconds") + "Z",
        }
        stored, err = _write_result(context, payload)
        result["resultStored"] = stored
        if not stored:
            result["resultWriteError"] = err

    if not members:
        result["warning"] = (
            "没有可扫描的会员数据：定时触发需配置环境变量 SNAPSHOT_URL"
            "（指向后端写入的 snapshots/latest.json 临时签名链接），或直接在 event 里传 members"
        )
    return result


if __name__ == "__main__":
    demo = [
        {"memberNo": "M0001", "expireDate": "2026-12-16", "lastCheckinDate": "2026-11-20"},
        {"memberNo": "M0002", "expireDate": "2026-12-08", "lastCheckinDate": "2026-10-01"},
    ]
    print(handler({"today": "2026-12-01", "members": demo}, None))
