"""Renders PRIVACY.md and TERMS.md as server/public/privacy.html and terms.html, the pages the
website and the app's first screen link to."""
import html, re, pathlib

root = pathlib.Path(__file__).resolve().parent.parent

def inline(s):
    s = re.sub(r"\*\*(.+?)\*\*", r"<strong>\1</strong>", html.escape(s, quote=False))
    return re.sub(r"\[(.+?)\]\((\S+?)\)", r'<a href="\2">\1</a>', s)

def render(source, target):
    md = (root / source).read_text()
    title = md.split("\n", 1)[0].lstrip("# ").strip()

    out, in_table = [], False
    for line in md.split("\n"):
        if line.startswith("|"):
            cells = [c.strip() for c in line.strip("|").split("|")]
            if set("".join(cells)) <= set("-"):
                continue
            tag = "td" if in_table else "th"
            out.append(("" if in_table else "<table>") + "<tr>" + "".join(f"<{tag}>{inline(c)}</{tag}>" for c in cells) + "</tr>")
            in_table = True
            continue
        if in_table:
            out.append("</table>"); in_table = False
        if line.startswith("# "):
            out.append(f'<h1 class="serif">{inline(line[2:])}</h1>')
        elif line.startswith("## "):
            out.append(f'<h2 class="serif">{inline(line[3:])}</h2>')
        elif line.startswith("- "):
            if not out[-1].startswith("<li") and out[-1] != "<ul>":
                out.append("<ul>")
            out.append(f"<li>{inline(line[2:])}</li>")
        elif not line.strip():
            if out and out[-1].startswith("<li"):
                out.append("</ul>")
        else:
            out.append(f"<p>{inline(line)}</p>")
    if in_table:
        out.append("</table>")

    page = f"""<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title}</title><link rel="icon" href="/icon.png">
<style>
@font-face {{ font-family: "Figtree"; src: url(/fonts/figtree.ttf) format("truetype"); font-weight: 300 900; }}
@font-face {{ font-family: "Instrument Serif"; src: url(/fonts/instrument-serif.ttf) format("truetype"); }}
body {{ margin: 0; background: #F6F9F3; color: #13201A; font: 17px/1.6 "Figtree", system-ui, sans-serif; }}
main {{ max-width: 760px; margin: 0 auto; padding: 32px 24px 64px; }}
.serif {{ font-family: "Instrument Serif", Georgia, serif; font-weight: 400; }}
h1 {{ font-size: 52px; line-height: 1.05; margin: 24px 0 16px; }} h2 {{ font-size: 32px; margin: 40px 0 8px; }}
a {{ color: #1F6F4A; }} .back {{ font-family: "Instrument Serif", Georgia, serif; font-size: 32px; color: #0B3A24; text-decoration: none; }}
table {{ width: 100%; border-collapse: collapse; background: #fff; border-radius: 16px; overflow: hidden; font-size: 15px; }}
th, td {{ text-align: left; padding: 12px 14px; border-top: 1px solid #EDF2E8; vertical-align: top; }} th {{ background: #DDF7E6; }}
</style></head><body><main><a class="back" href="/">Reved</a>
{chr(10).join(out)}
<p style="margin-top:40px;color:#6F7A6B"><a href="https://www.coingecko.com/en/api">Data provided by CoinGecko</a></p>
</main></body></html>
"""
    (root / target).write_text(page)


render("PRIVACY.md", "server/public/privacy.html")
render("TERMS.md", "server/public/terms.html")
