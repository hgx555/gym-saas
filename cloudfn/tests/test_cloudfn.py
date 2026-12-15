# -*- coding: utf-8 -*-
"""云函数单元测试（不依赖华为云、不依赖数据库）。

运行（仓库根目录）：
    python -m unittest discover -s cloudfn/tests -v

覆盖任务书第三节的验收算式与第四节提醒规则：
  · 销售提成 1000.00 × 5%   = 50.00
  · 上课提成 100.00 × 1.2 × 3 = 360.00
  · 两者合计                = 410.00
  · 到期前第 15 日 / 第 7 日各一条提醒；连续 30 日未入场一条
  · 同一批会员数据重复触发不新增（existingKeys 幂等）
"""

import importlib.util
import os
import unittest
from datetime import date
from decimal import Decimal

def _load(name, rel_path):
    path = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), rel_path)
    spec = importlib.util.spec_from_file_location(name, path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

commission = _load("fn_commission", os.path.join("fn_commission", "index.py"))
reminder = _load("fn_reminder_daily", os.path.join("fn_reminder_daily", "index.py"))

class TestCommissionFn(unittest.TestCase):
    """V3-1 / V3-2 / V3-3：提成算式。"""

    def test_sales_1000_is_50(self):
        r = commission.handler({"type": "SALES", "saleAmount": "1000.00"}, None)
        self.assertTrue(r["ok"])
        self.assertEqual(r["salesCommission"], "50.00")
        self.assertEqual(r["teachingCommission"], "0.00")

    def test_sales_rate_is_configurable(self):
        r = commission.handler({"type": "SALES", "saleAmount": "1000.00", "saleRate": "0.08"}, None)
        self.assertEqual(r["salesCommission"], "80.00")

    def test_teaching_senior_100_3_sessions_is_360(self):
        r = commission.handler(
            {"type": "TEACHING", "coachLevel": "SENIOR", "hourlyFee": "100.00", "sessions": 3}, None)
        self.assertTrue(r["ok"])
        self.assertEqual(r["teachingCommission"], "360.00")
        self.assertEqual(r["detail"][0]["coefficient"], "1.2")

    def test_teaching_junior_coefficient_is_1(self):
        r = commission.handler(
            {"type": "TEACHING", "coachLevel": "JUNIOR", "hourlyFee": "80.00", "sessions": 2}, None)
        self.assertEqual(r["teachingCommission"], "160.00")

    def test_total_is_410_when_both(self):
        r = commission.handler(
            {"type": ["SALES", "TEACHING"], "saleAmount": "1000.00",
             "coachLevel": "SENIOR", "hourlyFee": "100.00", "sessions": 3}, None)
        self.assertEqual(r["salesCommission"], "50.00")
        self.assertEqual(r["teachingCommission"], "360.00")
        self.assertEqual(r["total"], "410.00")

    def test_explicit_coefficient_overrides_level(self):
        r = commission.handler(
            {"type": "TEACHING", "hourlyFee": "100", "sessions": 1, "coefficient": "1.5"}, None)
        self.assertEqual(r["teachingCommission"], "150.00")

    def test_no_float_error_on_repeating_decimal(self):
        # 0.1 + 0.2 那类浮点问题不能出现在金额上
        r = commission.handler({"type": "SALES", "saleAmount": "0.10", "saleRate": "0.05"}, None)
        self.assertEqual(r["salesCommission"], "0.01")

    def test_negative_amount_rejected(self):
        r = commission.handler({"type": "SALES", "saleAmount": "-1"}, None)
        self.assertFalse(r["ok"])
        self.assertIn("不能为负数", r["error"])

    def test_bad_rate_rejected(self):
        r = commission.handler({"type": "SALES", "saleAmount": "100", "saleRate": "1.5"}, None)
        self.assertFalse(r["ok"])
        self.assertIn("saleRate", r["error"])

    def test_unknown_level_rejected_without_coefficient(self):
        r = commission.handler(
            {"type": "TEACHING", "coachLevel": "MASTER", "hourlyFee": "100", "sessions": 1}, None)
        self.assertFalse(r["ok"])

    def test_string_event_is_parsed(self):
        r = commission.handler('{"type": "SALES", "saleAmount": "1000"}', None)
        self.assertEqual(r["salesCommission"], "50.00")

    def test_trace_id_passthrough(self):
        r = commission.handler({"type": "SALES", "saleAmount": "1", "traceId": "abc123"}, None)
        self.assertEqual(r["traceId"], "abc123")
        self.assertEqual(r["source"], "HUAWEI_FUNCTIONGRAPH")

class TestReminderFn(unittest.TestCase):
    """V11-2 / V11-3：提醒规则与幂等。"""

    TODAY = date(2026, 12, 1)

    def test_expiry_15_and_7(self):
        members = [
            {"memberNo": "M0002", "expireDate": "2026-12-16", "lastCheckinDate": "2026-11-30"},
            {"memberNo": "M0003", "expireDate": "2026-12-08", "lastCheckinDate": "2026-11-30"},
        ]
        out = reminder.build_reminders(members, self.TODAY)
        types = {(r["memberNo"], r["bizType"]) for r in out}
        self.assertIn(("M0002", "EXPIRY_15"), types)
        self.assertIn(("M0003", "EXPIRY_7"), types)
        self.assertEqual(len(out), 2)

    def test_no_reminder_on_other_days(self):
        members = [{"memberNo": "M0009", "expireDate": "2026-12-20", "lastCheckinDate": "2026-11-30"}]
        self.assertEqual(reminder.build_reminders(members, self.TODAY), [])

    def test_inactive_30_boundary(self):
        # 恰好 30 天：应提醒
        out = reminder.build_reminders(
            [{"memberNo": "M1", "expireDate": None, "lastCheckinDate": "2026-11-01"}], self.TODAY)
        self.assertEqual([r["bizType"] for r in out], ["INACTIVE_30"])
        # 29 天：不提醒
        out = reminder.build_reminders(
            [{"memberNo": "M1", "expireDate": None, "lastCheckinDate": "2026-11-02"}], self.TODAY)
        self.assertEqual(out, [])

    def test_object_key_is_deterministic(self):
        r = {"bizType": "EXPIRY_15", "memberNo": "M0001", "remindDate": "2026-12-01"}
        self.assertEqual(reminder.object_key(r), "reminders/2026-12-01/M0001/EXPIRY_15.json")
        self.assertEqual(reminder.object_key(r), reminder.object_key(dict(r)))

    def test_handler_idempotent_with_existing_keys(self):
        event = {
            "today": "2026-12-01",
            "members": [{"memberNo": "M0002", "expireDate": "2026-12-16",
                         "lastCheckinDate": "2026-11-30"}],
        }
        first = reminder.handler(event, None)
        self.assertEqual(first["created"], 1)
        self.assertEqual(first["skipped"], 0)

        second = reminder.handler(dict(event, existingKeys=first["keys"]), None)
        self.assertEqual(second["created"], 0)
        self.assertEqual(second["skipped"], 1)
        self.assertEqual(second["keys"], [])

    def test_member_without_number_is_skipped(self):
        out = reminder.build_reminders([{"expireDate": "2026-12-16"}], self.TODAY)
        self.assertEqual(out, [])

if __name__ == "__main__":

    unittest.main(verbosity=2)
