# -*- coding: utf-8 -*-
"""
Markdown -> DOCX 转换器（小组内部工具）

用途：把 docs/ 下的 Markdown 正文渲染成带样式的 Word，方便发群和评审。
支持：# 标题、段落、表格、代码块、列表、引用、**加粗**、`行内代码`。

用法：
    python scripts/md2docx.py <输入.md> <输出.docx> "<标题>" "<副标题>" [署名行1] [署名行2] ...

示例：
    python scripts/md2docx.py docs/00-小组整体计划.md docs/00-小组整体计划.docx \
        "健身房 SaaS 管理系统" "小组整体计划" "文档编号：PLAN-001" "版本：v1.1"

注意：
- 正文里第一个 H1 会被跳过（封面已经有标题）。
- 生成的是"快照"：改完 Markdown 要重新跑一次，否则 docx 是旧的。
"""

import io
import re
import sys

from docx import Document
from docx.enum.table import WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

BODY_FONT = "微软雅黑"
HEAD_FONT = "微软雅黑"
CODE_FONT = "Consolas"

INLINE = re.compile(r"(\*\*.+?\*\*|`[^`]+`)")


def set_east_asia(run_or_style, font_name):
    """python-docx 只设 font.name 不能保证中文生效，必须显式写 w:eastAsia。"""
    rpr = run_or_style._element.get_or_add_rPr()
    rfonts = rpr.find(qn("w:rFonts"))
    if rfonts is None:
        rfonts = OxmlElement("w:rFonts")
        rpr.append(rfonts)
    rfonts.set(qn("w:eastAsia"), font_name)
    rfonts.set(qn("w:ascii"), font_name)
    rfonts.set(qn("w:hAnsi"), font_name)


def shade(el, hex_fill):
    is_para = el.tag == qn("w:p")
    pr = el.find(qn("w:pPr")) if is_para else el.find(qn("w:tcPr"))
    if pr is None:
        pr = OxmlElement("w:pPr" if is_para else "w:tcPr")
        el.insert(0, pr)
    shd = OxmlElement("w:shd")
    shd.set(qn("w:val"), "clear")
    shd.set(qn("w:color"), "auto")
    shd.set(qn("w:fill"), hex_fill)
    pr.append(shd)


def add_inline(paragraph, text, base_size=None, base_color=None):
    for part in INLINE.split(text):
        if not part:
            continue
        if part.startswith("**") and part.endswith("**") and len(part) > 4:
            run = paragraph.add_run(part[2:-2])
            run.bold = True
        elif part.startswith("`") and part.endswith("`") and len(part) > 2:
            run = paragraph.add_run(part[1:-1])
            run.font.name = CODE_FONT
            run.font.size = Pt((base_size or 10.5) - 0.5)
            if base_color:
                run.font.color.rgb = base_color
            continue
        else:
            run = paragraph.add_run(part)
        if base_size:
            run.font.size = Pt(base_size)
        if base_color:
            run.font.color.rgb = base_color


def style_base(doc):
    normal = doc.styles["Normal"]
    normal.font.name = BODY_FONT
    normal.font.size = Pt(10.5)
    set_east_asia(normal, BODY_FONT)
    pf = normal.paragraph_format
    pf.line_spacing = 1.45
    pf.space_after = Pt(4)

    for lvl, size in ((1, 18), (2, 15), (3, 13), (4, 11.5)):
        st = doc.styles["Heading %d" % lvl]
        st.font.name = HEAD_FONT
        st.font.size = Pt(size)
        st.font.bold = True
        st.font.color.rgb = RGBColor(0x1F, 0x2D, 0x3D)
        set_east_asia(st, HEAD_FONT)
        st.paragraph_format.space_before = Pt(14 if lvl <= 2 else 10)
        st.paragraph_format.space_after = Pt(6)

    for sec in doc.sections:
        sec.left_margin = Cm(2.4)
        sec.right_margin = Cm(2.4)
        sec.top_margin = Cm(2.2)
        sec.bottom_margin = Cm(2.2)


def add_cover(doc, title, subtitle, meta_lines):
    for _ in range(5):
        doc.add_paragraph()

    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = p.add_run(title)
    r.font.size = Pt(30)
    r.font.bold = True
    r.font.color.rgb = RGBColor(0x1F, 0x2D, 0x3D)
    set_east_asia(r, HEAD_FONT)

    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    r = p.add_run(subtitle)
    r.font.size = Pt(13)
    r.font.color.rgb = RGBColor(0x60, 0x6A, 0x76)
    set_east_asia(r, BODY_FONT)

    for _ in range(6):
        doc.add_paragraph()

    for line in meta_lines:
        p = doc.add_paragraph()
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        r = p.add_run(line)
        r.font.size = Pt(11)
        r.font.color.rgb = RGBColor(0x40, 0x48, 0x54)
        set_east_asia(r, BODY_FONT)

    doc.add_page_break()


def add_table(doc, rows):
    data = []
    for idx, row in enumerate(rows):
        cells = [c.strip() for c in row.strip().strip("|").split("|")]
        if idx == 1 and re.match(r"^[\s:|-]+$", "".join(cells)):
            continue  # 分隔行 |---|---|
        data.append(cells)
    if not data:
        return

    cols = max(len(r) for r in data)
    table = doc.add_table(rows=len(data), cols=cols)
    table.style = "Table Grid"
    table.alignment = WD_TABLE_ALIGNMENT.CENTER

    for ri, cells in enumerate(data):
        for ci in range(cols):
            cell = table.cell(ri, ci)
            cell.text = ""
            para = cell.paragraphs[0]
            para.paragraph_format.space_after = Pt(1)
            para.paragraph_format.line_spacing = 1.15
            add_inline(para, cells[ci] if ci < len(cells) else "", base_size=9)
            if ri == 0:
                for run in para.runs:
                    run.bold = True
                shade(cell._element, "E8EDF3")

    # 表头跨页重复
    tr_pr = table.rows[0]._tr.get_or_add_trPr()
    header = OxmlElement("w:tblHeader")
    header.set(qn("w:val"), "true")
    tr_pr.append(header)

    doc.add_paragraph()


def convert(md_path, docx_path, title, subtitle, meta_lines):
    with io.open(md_path, "r", encoding="utf-8") as f:
        lines = f.read().split("\n")

    doc = Document()
    style_base(doc)
    add_cover(doc, title, subtitle, meta_lines)

    i, n = 0, len(lines)
    first_h1 = True
    while i < n:
        line = lines[i].rstrip()
        stripped = line.strip()

        if not stripped:
            i += 1
            continue

        # 代码块
        if stripped.startswith("```"):
            i += 1
            buf = []
            while i < n and not lines[i].strip().startswith("```"):
                buf.append(lines[i])
                i += 1
            i += 1
            p = doc.add_paragraph()
            p.paragraph_format.left_indent = Cm(0.4)
            p.paragraph_format.space_before = Pt(4)
            p.paragraph_format.space_after = Pt(8)
            p.paragraph_format.line_spacing = 1.15
            shade(p._element, "F4F6F8")
            r = p.add_run("\n".join(buf))
            r.font.name = CODE_FONT
            r.font.size = Pt(8.5)
            set_east_asia(r, CODE_FONT)
            continue

        # 表格
        if stripped.startswith("|") and i + 1 < n and re.match(
                r"^\s*\|[\s:|-]+\|\s*$", lines[i + 1]):
            rows = []
            while i < n and lines[i].strip().startswith("|"):
                rows.append(lines[i].strip())
                i += 1
            add_table(doc, rows)
            continue

        # 标题
        m = re.match(r"^(#{1,6})\s+(.*)$", stripped)
        if m:
            level = len(m.group(1))
            text = m.group(2).strip()
            if level == 1 and first_h1:
                first_h1 = False  # 封面已有标题，跳过
                i += 1
                continue
            p = doc.add_heading(level=min(level, 4))
            add_inline(p, text)
            i += 1
            continue

        # 分隔线
        if re.match(r"^(-{3,}|\*{3,})$", stripped):
            p = doc.add_paragraph()
            p.paragraph_format.space_before = Pt(2)
            p.paragraph_format.space_after = Pt(2)
            pr = p._element.get_or_add_pPr()
            pbdr = OxmlElement("w:pBdr")
            bottom = OxmlElement("w:bottom")
            bottom.set(qn("w:val"), "single")
            bottom.set(qn("w:sz"), "6")
            bottom.set(qn("w:color"), "D0D5DB")
            pbdr.append(bottom)
            pr.append(pbdr)
            i += 1
            continue

        # 引用
        if stripped.startswith(">"):
            p = doc.add_paragraph()
            p.paragraph_format.left_indent = Cm(0.6)
            add_inline(p, stripped.lstrip(">").strip(), base_size=10,
                       base_color=RGBColor(0x5A, 0x63, 0x70))
            shade(p._element, "F7F8FA")
            i += 1
            continue

        # 无序列表
        m = re.match(r"^(\s*)[-*]\s+(.*)$", line)
        if m:
            style = "List Bullet" if len(m.group(1)) < 2 else "List Bullet 2"
            p = doc.add_paragraph(style=style)
            add_inline(p, m.group(2))
            i += 1
            continue

        # 有序列表
        m = re.match(r"^(\s*)(\d+)\.\s+(.*)$", line)
        if m:
            p = doc.add_paragraph(style="List Number")
            add_inline(p, m.group(3))
            i += 1
            continue

        # 普通段落
        p = doc.add_paragraph()
        add_inline(p, stripped)
        i += 1

    doc.save(docx_path)
    print("saved:", docx_path)


if __name__ == "__main__":
    if len(sys.argv) < 5:
        print(__doc__)
        sys.exit(1)
    convert(sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4], sys.argv[5:])
