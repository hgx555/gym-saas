# -*- coding: utf-8 -*-
"""
提成计算函数 —— 需求规定"销售提成和上课提成须由华为云函数工作流计算"。

入口：handler(event, context)

入参（v2 增加可选的费率/系数，缺省时仍用任务书规定值，向后兼容）：

  1) 销售提成
     {"type": "SALES", "saleAmount": "1000.00", "saleRate": "0.05"}
     -> 销售提成 = 售卡金额 × saleRate（缺省 0.05）

  2) 上课提成
     {"type": "TEACHING", "coachLevel": "SENIOR", "hourlyFee": "100.00", "sessions": 3,
      "coefficient": "1.2"}
     -> 上课提成 = 课时费 × 系数 × 节数
        coefficient 显式传入时用它；否则按 coachLevel 取（JUNIOR 1.0 / SENIOR 1.2）

出参：
  {"ok": true, "salesCommission":"0.00", "teachingCommission":"360.00", "total":"360.00",
   "traceId":"...", "calcAt":"2026-11-27T15:00:00", "detail":[...], "source":"HUAWEI_FUNCTIONGRAPH"}

精度：全程 Decimal，四舍五入到分；对外一律字符串，避免浮点误差。
"""

import json
import uuid
from datetime import datetime
from decimal import Decimal, ROUND_HALF_UP

# ----------------------- 业务常量（任务书规定的缺省值） -----------------------
SALES_RATE = Decimal("0.05")          # 销售提成比例 5%
COEFFICIENT = {                       # 教练等级 -> 课时费系数
    "JUNIOR": Decimal("1.0"),
    "SENIOR": Decimal("1.2"),
}
CENT = Decimal("0.01")


def _dec(value, default="0"):
    """安全转 Decimal，空值/None 用默认值。"""
    if value is None or str(value).strip() == "":
        return Decimal(str(default))
    return Decimal(str(value))


def _money(value):
    """金额统一：保留两位小数、四舍五入、返回字符串。"""
    return str(Decimal(value).quantize(CENT, rounding=ROUND_HALF_UP))


def _calc_sales(event):
    amount = _dec(event.get("saleAmount"))
    if amount < 0:
        raise ValueError("售卡金额不能为负数")

    # 店长可配置的费率，缺省 5%
    rate = _dec(event.get("saleRate"), SALES_RATE)
    if rate <= 0 or rate > 1:
        raise ValueError("saleRate 必须在 (0, 1] 之间")

    commission = amount * rate
    return _money(commission), {
        "rule": "销售提成 = 售卡金额 × 销售费率",
        "saleAmount": _money(amount),
        "rate": str(rate),
        "result": _money(commission),
    }


def _calc_teaching(event):
    hourly_fee = _dec(event.get("hourlyFee"))
    sessions = int(event.get("sessions") or 0)
    if hourly_fee < 0 or sessions < 0:
        raise ValueError("课时费与节数不能为负数")

    # 系数优先级：显式 coefficient > coachLevel 查表 > JUNIOR
    if event.get("coefficient") is not None and str(event.get("coefficient")).strip() != "":
        coef = _dec(event.get("coefficient"))
        if coef <= 0:
            raise ValueError("coefficient 必须大于 0")
        level = str(event.get("coachLevel") or "CUSTOM").upper()
    else:
        level = str(event.get("coachLevel", "JUNIOR")).upper()
        if level not in COEFFICIENT:
            raise ValueError("教练等级只能是 JUNIOR 或 SENIOR，或直接传 coefficient")
        coef = COEFFICIENT[level]

    commission = hourly_fee * coef * sessions
    return _money(commission), {
        "rule": "上课提成 = 课时费 × 系数 × 节数",
        "hourlyFee": _money(hourly_fee),
        "coefficient": str(coef),
        "coachLevel": level,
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
    print(handler({"type": "SALES", "saleAmount": "1000", "saleRate": "0.08"}, None))
    print(handler({"type": "TEACHING", "hourlyFee": "100", "sessions": 3,
                   "coefficient": "1.5"}, None))
