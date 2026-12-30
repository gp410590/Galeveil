"""Read-only cue measurements for local assets. Only numeric data is printed."""
import json, zipfile, re, subprocess, sys
from pathlib import Path
import numpy as np

def from_jar(path):
    with zipfile.ZipFile(path) as z:
        return z.read('assets/galeveil/sounds/inhale.ogg')

def decode(data, speed):
    pcm = subprocess.check_output(['ffmpeg','-v','error','-i','pipe:0','-ac','1','-ar','48000',
                                  '-f','f32le','pipe:1'],input=data)
    # Work at a fixed 48kHz, adjusting the vanilla cue to the creeper's 0.5 pitch.
    if speed != 1:
        pcm = subprocess.check_output(['ffmpeg','-v','error','-f','f32le','-ac','1','-ar',str(int(48000*speed)),
                                      '-i','pipe:0','-ar','48000','-f','f32le','pipe:1'],input=pcm)
    a=np.frombuffer(pcm,'<f4').astype(np.float64)[:72000]
    return np.pad(a,(0,72000-a.size))
def stats(x):
    f=np.fft.rfftfreq(len(x),1/48000)
    power=abs(np.fft.rfft(x))**2
    report = subprocess.run(['ffmpeg','-hide_banner','-f','f32le','-ac','1','-ar','48000','-i','pipe:0',
                             '-af','ebur128=framelog=verbose','-f','null','-'],input=x.astype('<f4').tobytes(),
                             stderr=subprocess.PIPE,check=True).stderr.decode('utf8','ignore')
    def rms(a,b): return round(float(10*np.log10(np.mean(x[round(a*48000):round(b*48000)]**2))),2)
    return dict(first_300ms_dBFS=rms(0,.30),rms_dBFS=rms(0,1.5),peak_dBFS=round(float(20*np.log10(abs(x).max())),2),
                loudness_LUFS=float(re.findall(r'I:\s+(-?\d+\.\d+) LUFS',report)[-1]),
                energy_2_5k_percent=round(float(100*power[(f>=2000)&(f<5000)].sum()/power.sum()),2),
                max_100Hz_band_percent=round(float(100*np.bincount((f/100).astype(int),weights=power).max()/power.sum()),2),
                time_bins_dBFS=[rms(i/10,(i+1)/10) for i in range(15)])
if __name__=='__main__':
    assets=Path(sys.argv[1])
    h=json.loads((assets/'indexes/5.json').read_text())['objects']['minecraft/sounds/random/fuse.ogg']['hash']
    vanilla=(assets/'objects'/h[:2]/h).read_bytes()
    results={'MC 1.20.1':stats(decode(vanilla,.5))}
    for file in sys.argv[2:]:
        results[Path(file).name]=stats(decode(from_jar(file),1))
    print(json.dumps(results,indent=2))
