"""Launch only a local, opt-in, dedicated-number pilot. No network calls."""
import os
from reception import Reception, create_server
if __name__ == "__main__":
    reception=Reception(os.environ["NEXORA_VOICE_OWNER"],os.environ["NEXORA_VOICE_ORIGIN"],
                        os.environ["NEXORA_VOICE_ACCOUNT_SID"],os.environ["NEXORA_VOICE_NUMBER"])
    server=create_server(reception,os.environ["NEXORA_VOICE_PROVIDER_TOKEN"],
                         os.environ["NEXORA_VOICE_OPERATOR_TOKEN"],("127.0.0.1",8790))
    try:
        server.serve_forever()
    finally:
        server.server_close()
