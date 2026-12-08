"""Run on the backend host after verifying UID and site ownership out of band."""
import argparse
from cloud import catalog
from store import migrate, transaction

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("uid")
    parser.add_argument("device",choices=list(catalog()))
    parser.add_argument("role",choices=["viewer","operator","admin","revoke"])
    args=parser.parse_args()
    migrate()
    with transaction() as q:
        if args.role=="revoke":
            q("DELETE FROM membership WHERE uid=? AND device=?",(args.uid,args.device))
        else:
            q("INSERT INTO membership VALUES(?,?,?) ON CONFLICT(uid,device) DO UPDATE SET role=excluded.role",(args.uid,args.device,args.role))

if __name__=="__main__":
    main()
