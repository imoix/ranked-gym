"""Deterministic synthetic QA plan. Coverage here means cases were *specified*, not run."""
import csv,itertools,sys
from pathlib import Path
OUT=Path(__file__).resolve().parent
F={
"journey":["setup","workout","nutrition","stats","backup","coach","lock","home"],
"language":["ru","en"],
"theme":["carbon","amoled","light","system","midnight","obsidian","graphite"],
"font":["100%","150%","200%"],
"screen":["320x640dp","412x915dp","640x320dp"],
"input":["touch","TalkBack","keyboard"],
"motion":["normal","system_off"],
}
ACTION={
"setup":"Fresh synthetic profile; enter long bilingual name; forward/back; change language; retain draft then finish.",
"workout":"Quick start; enter decimal load 12.5 / 12,5; move focus with IME open; switch language mid-session; background/lock then return; save one set exactly once.",
"nutrition":"Create fictional food with a long RU/EN label; fill and save quantity; review diary (no data inferred).",
"stats":"Open aggregate with empty/missing/partial points then synthetic data; use alternate text/list, filter, and return to prior focus.",
"backup":"Read preview; cancel without changing baseline; pick synthetic file; read sections; confirm replace; read success; rollback original.",
"coach":"Default prompt excludes private markers; navigate preview, use back, cancel file chooser. The offline UI must not need any ChatGPT account.",
"lock":"Turn on PIN in synthetic profile, cover/render recents, background and return; cancel fake biometric, unlock using test credential; no previous frame visible before unlock.",
"home":"Reorder/hide rank/series/body; hide all; quick start and five labelled destinations remain reachable; reset; preserve order after restart.",
}
def pairs(vals):
    return tuple((i,vals[i],j,vals[j]) for i in range(len(vals)) for j in range(i+1,len(vals)))
# Greedy set cover. Add each pair on demand and fill other fields with the values covering
# the most currently untested pairs (tie-break by declaration order).
values=list(F.values())
wanted={(i,a,j,b) for i,v in enumerate(values) for j,w in enumerate(values) if i<j for a in v for b in w}
remaining=set(wanted);cases=[]
while remaining:
    i,a,j,b=min(remaining); combo=[None]*len(values);combo[i]=a;combo[j]=b
    for k in range(len(values)):
        if combo[k]!=None:continue
        def score(v):
            return sum(((h,s,k,v) if h<k else (k,v,h,s)) in remaining for h,s in enumerate(combo) if s is not None)
        combo[k]=max(values[k],key=score)
    combo=tuple(combo);remaining.difference_update(pairs(combo));cases.append(combo)
assert {pair for row in cases for pair in pairs(row)}==wanted
with (OUT/"B04-03-ui.csv").open("w",newline="",encoding="utf-8-sig") as fp:
    w=csv.writer(fp);w.writerow(["case",*F,"action","expected","status","device_build","artifact","defect","retest"])
    for n,row in enumerate(cases,1):
        w.writerow([f"UI{n:03}",*row,ACTION[row[0]],"All actions reachable; focus order and selected state spoken; text and visible shape communicate state; no clipped mandatory fields or hidden IME action; no data loss.","NOT_RUN","","","",""])
print(len(cases),"specified cases,",len(wanted),"two-way combinations, 0 observed device journeys")
