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

幂等（三层）：
  1. existingKeys：后端把"库里今天已有的对象键"传进来，命中即 skipped（手动触发路径）；
  2. OBS 对象键：若配置了 OBS_BUCKET，写之前先 headObject 判存（定时触发路径）；
  3. 数据库唯一键 (biz_type, member_no, remind_date)：后端落库时兜底。

规则：
  到期前第 15 日、第 7 日各一条；连续 30 日无入场一条。
"""

import json
import os
import uuid
from datetime import date, datetime

# 提醒类型
EXPIRY_15 = "EXPIRY_15"
EXPIRY_7 = "EXPIRY_7"
INACTIVE_30 = "INACTIVE_30"

# 后端写入的会员快照对象键（ADR-08）：定时触发器从这里取数据
SNAPSHOT_KEY = "snapshots/latest.json"


def _parse_date(text):
    return datetime.strptime(str(text)[:10], "%Y-%m-%d").date()


def build_reminders(members, today):
    """纯函数：给定会员快照和"今天"，返回应该生成的提醒列表。便于单元测试。"""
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
    """确定性对象键 === 幂等键。同会员、同类型、同一天，key 必然相同。"""
    return "reminders/{}/{}/{}.json".format(
        reminder["remindDate"], reminder["memberNo"], reminder["bizType"])


def _obs_client():
    """配置了 OBS 才返回客户端；否则返回 None（纯 event 模式）。"""
    bucket = os.environ.get("OBS_BUCKET")
    if not bucket:
        return None
    try:
        from obs import ObsClient  # esdk-obs-python
        return ObsClient(
            access_key_id=os.environ.get("OBS_AK", ""),
            secret_access_key=os.environ.get("OBS_SK", ""),
            server=os.environ.get("OBS_ENDPOINT", "obs.cn-north-4.myhuaweicloud.com"),
        )
    except Exception:
        return None


def _load_snapshot(client, bucket):
    """定时触发路径：从 OBS 读后端写好的会员快照（ADR-08）。

    定时触发器拿不到本地 MySQL，event 里只有触发器时间；
    后端每次手动触发时会把 {"today","members"} 写到 snapshots/latest.json，
    定时任务读同一份快照 + 同一份代码 => 两者结果必然一致。
    读不到就返回 None，由调用方给出明确提示（不要静默返回 0 条让人以为跑成功了）。
    """
    if client is None or not bucket:
        return None
    try:
        resp = client.getObject(bucket, SNAPSHOT_KEY)
        status = getattr(resp, "status", 500)
        if status >= 300:
            return None
        body = resp.body
        raw = body.read() if hasattr(body, "read") else body
        if not raw:
            return None
        if isinstance(raw, bytes):
            raw = raw.decode("utf-8")
        snapshot = json.loads(raw)
        return snapshot if isinstance(snapshot, dict) else None
    except Exception:
        return None


def handler(event, context):
    if isinstance(event, (str, bytes)):
        event = json.loads(event or "{}")
    if not isinstance(event, dict):
        event = {}

    trace_id = str(event.get("traceId") or uuid.uuid4().hex[:16])
    members = event.get("members") or []
    existing = set(event.get("existingKeys") or [])

    client = _obs_client()
    bucket = os.environ.get("OBS_BUCKET")

    # 数据来源：手动触发（event 带 members）> OBS 快照（定时触发）
    data_source = "EVENT" if members else None
    snapshot_today = None
    if not members:
        snapshot = _load_snapshot(client, bucket)
        if snapshot:
            members = snapshot.get("members") or []
            snapshot_today = snapshot.get("today")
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
        if client is not None:
            try:
                exists = client.headObject(bucket, key).status < 300
            except Exception:
                exists = False
            if exists:
                skipped += 1
                continue
            try:
                client.putObject(bucket, key,
                                 json.dumps(r, ensure_ascii=False).encode("utf-8"),
                                 headers={"ContentType": "application/json"})
            except Exception:
                # 写 OBS 失败时不阻塞，交给后端按唯一键兜底
                pass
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
    if not members:
        # 定时触发但没拿到快照：明确报出来，而不是返回 created=0 让人以为"今天没提醒"
        result["warning"] = (
            "没有可扫描的会员数据：定时触发需要在 OBS 配置 snapshots/latest.json 快照"
            "（后端每次手动触发都会写入该快照），或直接在 event 里传 members"
        )
    return result


if __name__ == "__main__":
    demo = [
        {"memberNo": "M0001", "expireDate": "2026-12-16", "lastCheckinDate": "2026-11-20"},
        {"memberNo": "M0002", "expireDate": "2026-12-08", "lastCheckinDate": "2026-10-01"},
    ]
    print(handler({"today": "2026-12-01", "members": demo}, None))
    print(handler({"today": "2026-12-01", "members": demo,
                   "existingKeys": ["reminders/2026-12-01/M0002/EXPIRY_7.json"]}, None))
