"""Draws the launcher icon. One drawing gives the store picture and the Android files. Run: python3 tools/icon.py"""
import math, os
here = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
res = here + "/app/src/main/res"
SKY = ["#4AA3FF", "#6F63E3", "#1B1F52"]
arc = lambda x: 356 - 524 * ((x - 84) / 344) * (1 - (x - 84) / 344)
sx, sr, mx, mr = 162, 62, 366, 58
sy, my = arc(sx), arc(mx)
STARS = [(318, 122, 7), (392, 150, 6), (430, 212, 5)]
P = "M84 356 Q256 94 428 356"
rays = "".join(f"M{sx+math.cos(a)*sr*1.32:.1f} {sy+math.sin(a)*sr*1.32:.1f} L{sx+math.cos(a)*sr*1.66:.1f} {sy+math.sin(a)*sr*1.66:.1f} " for a in (math.pi*i/4 for i in range(8)))
pt = lambda d: f"{mx+mr*math.cos(math.radians(d)):.1f} {my+mr*math.sin(math.radians(d)):.1f}"
moon = f"M{pt(-80)} A{mr} {mr} 0 1 0 {pt(40)} A{mr*.9:.1f} {mr*.9:.1f} 0 0 1 {pt(-80)} Z"
disc = lambda x, y, r: f"M{x-r:.1f} {y:.1f} a{r:.1f} {r:.1f} 0 1 0 {2*r:.1f} 0 a{r:.1f} {r:.1f} 0 1 0 {-2*r:.1f} 0 Z"

def svg():
    st = "".join(f'<circle cx="{x}" cy="{y}" r="{r}" fill="#fff" opacity=".9"/>' for x, y, r in STARS)
    rad = lambda i, x, y, r, c: f'<radialGradient id="{i}" gradientUnits="userSpaceOnUse" cx="{x}" cy="{y}" r="{r}">' + "".join(f'<stop offset="{o}" stop-color="{k}" stop-opacity="{a}"/>' for o, k, a in c) + "</radialGradient>"
    return f'''<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512"><defs>
<linearGradient id="sky" gradientUnits="userSpaceOnUse" x1="0" y1="80" x2="470" y2="330"><stop offset="0" stop-color="{SKY[0]}"/><stop offset=".5" stop-color="{SKY[1]}"/><stop offset="1" stop-color="{SKY[2]}"/></linearGradient>
{rad("g1",sx,sy,150,[(0,"#FFD766",.6),(1,"#FFD766",0)])}{rad("g2",mx,my,120,[(0,"#DDE2FF",.45),(1,"#DDE2FF",0)])}
{rad("sun",sx-15,sy-20,sr*1.5,[(0,"#FFE98A",1),(.55,"#FFC53A",1),(1,"#FF9B2B",1)])}</defs>
<rect width="512" height="512" fill="url(#sky)"/><circle cx="{sx}" cy="{sy}" r="150" fill="url(#g1)"/><circle cx="{mx}" cy="{my}" r="120" fill="url(#g2)"/>
<path d="{P}" fill="none" stroke="#fff" stroke-opacity=".65" stroke-width="16" stroke-linecap="round"/>{st}
<path d="{rays}" stroke="#FFC53A" stroke-width="13" stroke-linecap="round"/><path d="{disc(sx,sy,sr)}" fill="url(#sun)"/><path d="{moon}" fill="#FFFBEA"/></svg>'''

# Android shows the middle 72 of 108 units, so the drawing is set inside that part.
HEAD = '<!-- Written by tools/icon.py. -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" xmlns:aapt="http://schemas.android.com/aapt" android:width="108dp" android:height="108dp" android:viewportWidth="768" android:viewportHeight="768">\n'
def fill(d, kind, attrs, stops):
    items = "".join(f'<item android:offset="{o}" android:color="{c}" />' for o, c in stops)
    return f'<path android:pathData="{d}"><aapt:attr name="android:fillColor"><gradient android:type="{kind}" {attrs}>{items}</gradient></aapt:attr></path>\n'
radial = lambda d, x, y, r, stops: fill(d, "radial", f'android:centerX="{x:.1f}" android:centerY="{y:.1f}" android:gradientRadius="{r:.1f}"', stops)
line = lambda d, c, w: f'<path android:pathData="{d}" android:strokeColor="{c}" android:strokeWidth="{w}" android:strokeLineCap="round" />\n'
solid = lambda d, c: f'<path android:pathData="{d}" android:fillColor="{c}" />\n'
group = lambda b: '<group android:translateX="128" android:translateY="128">\n' + b + "</group>\n"
stars = lambda c: "".join(solid(disc(*s), c) for s in STARS)
write = lambda n, t: open(f"{res}/{n}", "w").write(t)

if __name__ == "__main__":
    write("drawable/ic_bg.xml", HEAD + group(fill("M-128 -128 H640 V640 H-128 Z", "linear", 'android:startX="0" android:startY="80" android:endX="470" android:endY="330"', [(0, SKY[0]), (.5, SKY[1]), (1, SKY[2])])) + "</vector>\n")
    write("drawable/ic_fg.xml", HEAD + group(
        radial(disc(sx, sy, 150), sx, sy, 150, [(0, "#99FFD766"), (1, "#00FFD766")]) + radial(disc(mx, my, 120), mx, my, 120, [(0, "#73DDE2FF"), (1, "#00DDE2FF")])
        + line(P, "#A6FFFFFF", 16) + stars("#E6FFFFFF") + line(rays, "#FFC53A", 13)
        + radial(disc(sx, sy, sr), sx - 15, sy - 20, sr * 1.5, [(0, "#FFE98A"), (.55, "#FFC53A"), (1, "#FF9B2B")]) + solid(moon, "#FFFBEA")) + "</vector>\n")
    # One colour, for phones that tint icons to match the wallpaper.
    write("drawable/ic_mono.xml", HEAD + group(line(P, "#80FFFFFF", 16) + line(rays, "#FFFFFFFF", 13) + solid(disc(sx, sy, sr), "#FFFFFFFF") + solid(moon, "#FFFFFFFF")) + "</vector>\n")
    write("mipmap-anydpi-v26/ic_launcher.xml", '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android"><background android:drawable="@drawable/ic_bg" /><foreground android:drawable="@drawable/ic_fg" /><monochrome android:drawable="@drawable/ic_mono" /></adaptive-icon>\n')
    try:
        import cairosvg; os.makedirs(here + "/store", exist_ok=True); cairosvg.svg2png(svg().encode(), write_to=here + "/store/icon-512.png")
    except ImportError: print("cairosvg is missing, so the store picture was not drawn")
