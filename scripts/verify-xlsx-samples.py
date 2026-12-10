"""Independently read real app-produced XLSX files, using synthetic data only."""
from pathlib import Path
from openpyxl import load_workbook
import json

root = Path("app/build/qa-samples")
master = load_workbook(root / "HatchTracker-sample-master.xlsx")
assert master.sheetnames == ["Records", "Customers", "Products", "Methods", "Profile", "Settings", "Attachments", "Summary", "_Recovery"]
assert master["_Recovery"].sheet_state == "hidden"
r = master["Records"]
assert [c.value for c in r[1][:13]] == ["Day","Hatch","Customer Name","Flock Size","Method","Innovax ND-IBD 2000 D","Innovax ND-IBD 4000 D","Innovax ILT-IBD 2000 D","H9 PAMP","H9+ND PAMP","Excenel","Spray","Other"]
assert r["C2"].value == "عميل اختبار"
assert r["D2"].value == 12000 and r["D3"].value == 18000
assert r["F2"].value == 1.25 and r["F3"].value == 2.75
assert r["N2"].value == "=1+1" and r["N2"].data_type == "s"
assert r.freeze_panes == "A2" and r.auto_filter.ref
assert master["Summary"]["B2"].value == 30000
assert master["Attachments"]["H2"].value == "مرفق اختبار"
assert master["Attachments"]["B2"].value == "h1"
assert master["Settings"]["B4"].value == "false"
report = load_workbook(root / "HatchTracker-sample-report.xlsx", data_only=False)
assert report.sheetnames == ["Report","Summary","Customer totals","Records","Attachments"]
assert report["Records"]["D4"].value == "=SUM(D2:D3)"
assert report["Records"]["F4"].value == "=SUM(F2:F3)"
assert report["Records"]["D2"].data_type == "n"
assert report["Records"]["E1"].value == "Injection type"
assert report["Records"]["E2"].value == "SC"  # preserve historical method
assert report["Records"]["L1"].value == "Total quantity (unit unspecified)"
assert report["Records"]["L2"].value == 1.25
assert report["Records"]["L3"].value == 2.75
assert report["Records"]["L4"].value == "=SUM(L2:L3)"
assert "Spray" not in [c.value for c in report["Records"][1]]
assert "Other" not in [c.value for c in report["Records"][1]]
cached = load_workbook(root / "HatchTracker-sample-report.xlsx", data_only=True)
assert cached["Records"]["D4"].value == 30000
assert cached["Records"]["F4"].value == 4
assert cached["Records"]["L4"].value == 4
assert any(r[0] == "Total quantity (unit unspecified)" and r[1] == 4 for r in cached["Summary"].values)

assert len(report["Report"]._images) == 1
assert report["Customer totals"]["B2"].value == 30000
assert report["Attachments"]["F2"].value == "مرفق اختبار"
summary = load_workbook(root / "HatchTracker-sample-summary.xlsx")
assert summary.sheetnames == ["Report","Summary","Customer totals"]
assert not any(c.value == "QA Engineer" for row in summary["Report"] for c in row)
assert summary["Summary"]["B2"].value == 30000
(root / "independent-reader.json").write_text(json.dumps({"status":"PASS","reader":"openpyxl","synthetic":True,"verified":["schema A-M","Arabic text","numeric values","formula injection resistance","formulas","logo","attachment notes","summary privacy","hidden recovery"]}, indent=2))
print("PASS: independent XLSX reader")
