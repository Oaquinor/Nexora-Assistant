"""Read enrollment identifiers locally; does not expose any login or session tokens."""
import argparse,json
from .server import private_json
from .store import Store
def main():
    p=argparse.ArgumentParser()
    p.add_argument("--config",required=True)
    p.add_argument("action",choices=["enrollments"])
    args=p.parse_args()
    cfg=private_json(args.config)
    for row in Store(cfg["db"]).enrollments():print(json.dumps(row))
if __name__=="__main__":main()
