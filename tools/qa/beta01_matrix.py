#!/usr/bin/env python3
"""Write a blank evidence manifest. Running this script cannot pass any check."""
import argparse, csv, pathlib
def main():
    p=argparse.ArgumentParser();p.add_argument('--target',required=True,help='Exact versionName from candidate manifest, not a milestone nickname');p.add_argument('--out',type=pathlib.Path,required=True);a=p.parse_args()
    alphas=['0.%d.0-alpha%02d'%(i,i) for i in range(1,27)]
    if not a.target.strip() or a.target in alphas: raise ValueError('Expected exact beta candidate versionName')
    names='api profile gate source target checkpoint status build_sha apk_sha signer_sha fixture_id observed expected artifacts issue retest'.split()
    with a.out.open('x',encoding='utf-8',newline='') as f:
        w=csv.DictWriter(f,fieldnames=names);w.writeheader()
        def row(api,profile,gate,src,dst,check):w.writerow(dict(api=api,profile=profile,gate=gate,source=src,target=dst,checkpoint=check,status='NOT RUN'))
        for api in [34,36]:
            for profile in ['fresh-A','fresh-B']:
                row(api,profile,'B01.01','empty',a.target,'clean-install-reopen')
                for old in alphas:row(api,profile,'B01.02-direct',old,a.target,'install-over-source-compare-stable-and-derived')
                for old,new in zip(alphas,alphas[1:]+[a.target]):row(api,profile,'B01.02-chain',old,new,'hop-install-reopen-before-next')
                for text in ['alpha02-rgym','current-rgym','legacy-plan-v1','current-plan-v2','truncated-archive','wrong-password','cancel-SAF','corrupt-json','export-current-SAF-roundtrip']:
                    row(api,profile,'B01.02-import','synthetic',a.target,text)
                for text in ['empty-offline-onboarding','notes-PPL','home-no-equipment','warmup-start-timer','substitution-completion-progression','nutrition-report','trash-restore-derived-RP-XP-streak-calendar','backup-restore-new-profile']:
                    row(api,profile,'B01.03','synthetic',a.target,text)
                for text in ['input','effort-confirm','workout-finish','change-plan','import','restore-room-commit','restore-prefs-replay','archive-provider-write']:
                    for point in ['before-confirm','after-confirm']:
                        for delay in ['immediate','delayed']:
                            row(api,profile,'B01.04','synthetic',a.target,'/'.join((text,point,delay)))
                for text in ['midnight','zone-UTC-Chisinau','DST-forward-back','locale-ru-en']:
                    row(api,profile,'B01.04','synthetic',a.target,text)
if __name__=='__main__':main()
