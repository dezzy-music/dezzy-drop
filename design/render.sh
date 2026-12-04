#!/bin/sh
# uso: sh render.sh nombre [alto]   (renderiza design/nombre.html a design/nombre.png con Chrome)
D=C:/Users/dezzy/antigravity/Mochy-Music/design
"/c/Program Files/Google/Chrome/Application/chrome.exe" --headless=new --disable-gpu --hide-scrollbars --virtual-time-budget=2000 --user-data-dir=C:/Users/dezzy/AppData/Local/Temp/chr-$1 --window-size=${3:-1760},${2:-2250} --screenshot=$D/$1.png file:///$D/$1.html
