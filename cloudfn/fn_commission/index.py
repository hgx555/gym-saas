# -*- coding: utf-8 -*-
"""
提成计算函数 —— 需求规定"销售提成和上课提成须由华为云函数工作流计算"。

入口：handler(event, context)

入参二选一（也允许同时传，便于一次展示两项）：

  1) 销售提成
     {"type": "SALES", "saleAmount": "1000.00"}
     -> 销售提成 = 售卡金额 × 5%

  2) 上课提成
     {"type": "TEACHING", "coachLevel": "SENIOR", "hourlyFee": "100.00", "sessions": 3}
     -> 上课提成 = 课时费 × 系数 × 节数
        初级系数 1.0，高级系数 1.2

出参：
  {"salesCommission":"0.00", "teachingCommission":"360.00", "total":"360.00",
   "traceId":"...", "calcAt":"2026-11-27T15:00:00", "detail":[...]}

精度：全程 Decimal，四舍五入到分；对外一律字符串，避免浮点误差。
"""

import json
import uuid
from datetime import datetime
from decimal import Decimal, ROUND_HALF_UP

# ----------------------- 业务常量（与需求一致，改这里即可） -----------------------
SALES_RATE = Decimal("0.05")          # 销售提成比例 5%
COEFFICIENT = {                       # 教练等级 -> 课时费系数
    "JUNIOR": Decimal("1.0"),
    "SENIOR": Decimal("1.2"),
}
CENT = Decimal("0.01")


def _dec(value, default="0"):
    """安全转 Decimal，空值/None 用默认值。"""
    if value is None or str(value).strip() == "":
        return Decimal(default)
    return Decimal(str(value))


def _money(value):
    """金额统一：保留两位小数、四舍五入、返回字符串。"""
    return str(Decimal(value).quantize(CENT, rounding=ROUND_HALF_UP))


def _calc_sales(event):
    amount = _dec(event.get("saleAmount"))
    if amount < 0:
        raise ValueError("售卡金额不能为负数")
    commission = amount * SALES_RATE
    return _money(commission), {
        "rule": "销售提成 = 售卡金额 × 5%",
        "saleAmount": _money(amount),
        "rate": str(SALES_RATE),
        "result": _money(commission),
    }


def _calc_teaching(event):
    level = str(event.get("coachLevel", "JUNIOR")).upper()
    if level not in COEFFICIENT:
        raise ValueError("教练等级只能是 JUNIOR 或 SENIOR")
    hourly_fee = _dec(event.get("hourlyFee"))
    sessions = int(event.get("sessions") or 0)
    if hourly_fee < 0 or sessions < 0:
        raise ValueError("课时费与节数不能为负数")
    coef = COEFFICIENT[level]
    commission = hourly_fee * coef * sessions
    return _money(commission), {
        "rule": "上课提成 = 课时费 × 系数 × 节数",
        "hourlyFee": _money(hourly_fee),
        "coefficient": str(coef),
        "sessions": sessions,
        "result": _money(commission),
    }


def handler(event, context):
    # 定时触发器/HTTP 触发时 event 可能是字符串
    if isinstance(event, (str, bytes)):
        event = json.loads(event or "{}")
    if not isinstance(event, dict):
        event = {}

    trace_id = str(event.get("traceId") or uuid.uuid4().hex[:16])
    calc_at = datetime.now().strftime("%Y-%m-%dT%H:%M:%S")

    sales = Decimal("0")
    teaching = Decimal("0")
    details = []

    try:
        kinds = event.get("type")
        if kinds is None:
            # 没给 type 就按传了哪些字段分别算
            kinds = []
            if "saleAmount" in event:
                kinds.append("SALES")
            if event.get("hourlyFee") is not None:
                kinds.append("TEACHING")
        elif isinstance(kinds, str):
            kinds = [kinds]

        if "SALES" in kinds:
            s, d = _calc_sales(event)
            sales = Decimal(s)
            details.append(d)
        if "TEACHING" in kinds:
            t, d = _calc_teaching(event)
            teaching = Decimal(t)
            details.append(d)

        total = sales + teaching
        return {
            "ok": True,
            "salesCommission": _money(sales),
            "teachingCommission": _money(teaching),
            "total": _money(total),
            "detail": details,
            "traceId": trace_id,
            "calcAt": calc_at,
            "source": "HUAWEI_FUNCTIONGRAPH",
        }

    except Exception as exc:  # noqa: BLE001
        return {
            "ok": False,
            "error": str(exc),
            "traceId": trace_id,
            "calcAt": calc_at,
            "source": "HUAWEI_FUNCTIONGRAPH",
        }


# ----------------------- 本地自测 -----------------------
if __name__ == "__main__":
    print(handler({"type": "SALES", "saleAmount": "1000"}, None))
    print(handler({"type": "TEACHING", "coachLevel": "SENIOR",
                   "hourlyFee": "100", "sessions": 3}, None))
    print(handler({"saleAmount": "1000", "coachLevel": "SENIOR",
                   "hourlyFee": "100", "sessions": 3}, None))
