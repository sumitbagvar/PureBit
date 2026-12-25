set -e
mkdir -p media
music="aevalsrc='0.22*sin(2*PI*55*t)*(0.5+0.5*sin(2*PI*2*t))+0.12*sin(2*PI*440*t)+0.08*sin(2*PI*659*t)+0.04*sin(2*PI*5000*t)|0.22*sin(2*PI*55*t)*(0.5+0.5*sin(2*PI*2*t))+0.12*sin(2*PI*554*t)+0.05*sin(2*PI*8000*t)'"
ffmpeg -v error -y -f lavfi -i "gradients=s=600x600:c0=0x7a2f1f:c1=0xf0b050:x0=0:y0=0:x1=600:y1=600" -frames:v 1 a.jpg
ffmpeg -v error -y -f lavfi -i "gradients=s=600x600:c0=0x1f3f7a:c1=0x9fd0f0:x0=0:y0=600:x1=600:y1=0" -frames:v 1 b.jpg
ffmpeg -v error -y -f lavfi -i "$music:s=96000:d=90" -i a.jpg -map 0 -map 1 -c:v copy -disposition:v attached_pic -sample_fmt s32 -bits_per_raw_sample 24 -c:a flac -metadata title="Lossless 24-96" -metadata artist="Test Artist" -metadata album="Copper Evening" media/1.flac
ffmpeg -v error -y -f lavfi -i "$music:s=44100:d=60" -i b.jpg -map 0 -map 1 -c:v copy -c:a libmp3lame -b:a 320k -id3v2_version 3 -metadata title="शाम का गाना" -metadata artist="लोक कलाकार" -metadata album="Blue Morning" media/2.mp3
ffmpeg -v error -y -f lavfi -i "$music:s=44100:d=60" -c:a flac -sample_fmt s16 -metadata title="CD Quality" -metadata artist="Test Artist" -metadata album="Copper Evening" media/3.flac
