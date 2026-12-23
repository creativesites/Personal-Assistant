## All of the town's sound, synthesised on the device: marimba-like taps, a bike bell, a splash, a
## goat, and a gentle kalimba tune. No audio files to ship or license.
extends Node

const RATE := 22050
const GUARD := 16
## C major pentatonic, so anything played together sounds friendly.
const SCALE := [261.63, 293.66, 329.63, 392.0, 440.0, 523.25, 587.33, 659.25, 783.99, 880.0]

var enabled := true
var _sounds := {}
var _players: Array[AudioStreamPlayer] = []
var _music: AudioStreamPlayer
var _next := 0
var _rng := RandomNumberGenerator.new()
var _thread: Thread

func build() -> void:
	_rng.seed = 3
	for i in 8:
		var p := AudioStreamPlayer.new()
		add_child(p)
		_players.append(p)
	_music = AudioStreamPlayer.new()
	_music.volume_db = -15.0
	add_child(_music)
	_sounds = {
		"tap": _wave([_note(SCALE[5], 0.0, 0.18, 0.5)], 0.2),
		"step": _wave([_note(150.0, 0.0, 0.05, 0.16, 0.0)], 0.06),
		"open": _wave([_note(SCALE[3], 0.0, 0.3, 0.42), _note(SCALE[7], 0.08, 0.35, 0.42)], 0.46),
		"select": _wave([_note(SCALE[6], 0.0, 0.14, 0.4), _note(SCALE[8], 0.05, 0.16, 0.3)], 0.24),
		"send": _wave([_sweep(300, 900, 0.0, 0.35, 0.16), _note(SCALE[7], 0.2, 0.3, 0.3)], 0.55),
		"bell": _wave([_bell(2093.0, 0.0, 0.32), _bell(2093.0, 0.17, 0.32)], 0.8),
		"yay": _wave([_note(SCALE[2], 0.0, 0.4, 0.4), _note(SCALE[4], 0.1, 0.4, 0.4), _note(SCALE[5], 0.2, 0.4, 0.4), _note(SCALE[7], 0.3, 0.7, 0.45), _bell(1318.5, 0.42, 0.14)], 1.2),
		"festival": _wave(_fanfare(), 2.8),
		"splash": _wave([_noise(0.0, 0.6, 0.3), _note(SCALE[9], 0.02, 0.2, 0.18)], 0.65),
		"rustle": _wave([_noise(0.0, 0.3, 0.2), _noise(0.12, 0.25, 0.14)], 0.45),
		"chirp": _wave([_sweep(1800, 2700, 0.0, 0.09, 0.2), _sweep(2000, 3100, 0.13, 0.1, 0.2), _sweep(2400, 1900, 0.27, 0.1, 0.14)], 0.42),
		"goat": _wave([_bleat(0.0, 0.55, 0.3)], 0.6),
		"kick": _wave([_sweep(220, 70, 0.0, 0.14, 0.55)], 0.16),
		"soft": _wave([_note(SCALE[1], 0.0, 0.5, 0.3)], 0.55),
	}
	_thread = Thread.new()
	_thread.start(_compose)

func _exit_tree() -> void:
	if _thread and _thread.is_started():
		_thread.wait_to_finish()

func play(name: String, pitch := 1.0, volume_db := 0.0) -> void:
	if not enabled or not _sounds.has(name):
		return
	var p := _players[_next]
	_next = (_next + 1) % _players.size()
	p.stream = _sounds[name]
	p.pitch_scale = pitch
	p.volume_db = volume_db - 4.0
	p.play()

func set_enabled(on: bool) -> void:
	enabled = on
	if on and _music.stream and not _music.playing:
		_music.play()
	elif not on:
		_music.stop()
		for p in _players:
			p.stop()

func set_paused(paused: bool) -> void:
	_music.stream_paused = paused

## A sixteen-second kalimba loop, written off the main thread so the town opens at once.
func _compose() -> void:
	var beat := 0.5
	var melody := [5, -1, 7, 8, -1, 7, 5, -1, 4, -1, 5, 7, -1, -1, 4, -1, 5, -1, 7, 8, -1, 9, 8, -1, 7, -1, 5, 4, -1, 5, -1, -1]
	var bass := [0, 3, 4, 3, 0, 3, 1, 3]
	var parts := []
	for i in melody.size():
		if melody[i] >= 0:
			parts.append(_note(SCALE[melody[i]], i * beat, 0.9, 0.26))
	for i in bass.size():
		parts.append(_note(SCALE[bass[i]] * 0.5, i * beat * 4, 1.8, 0.2))
		parts.append(_note(SCALE[bass[i]], i * beat * 4 + beat * 2, 1.0, 0.1))
	var stream := _wave(parts, melody.size() * beat)
	stream.loop_mode = AudioStreamWAV.LOOP_FORWARD
	stream.loop_end = int(melody.size() * beat * RATE)
	_start_music.call_deferred(stream)

func _start_music(stream: AudioStreamWAV) -> void:
	_music.stream = stream
	if enabled:
		_music.play()

# ── Tiny synthesiser ─────────────────────────────────────────────────────────
func _note(freq: float, at: float, length: float, volume: float, shimmer := 0.35) -> Dictionary:
	return {"kind": "note", "f": freq, "at": at, "len": length, "vol": volume, "shimmer": shimmer}

func _bell(freq: float, at: float, volume: float) -> Dictionary:
	return {"kind": "bell", "f": freq, "at": at, "len": 0.55, "vol": volume}

func _sweep(from: float, to: float, at: float, length: float, volume: float) -> Dictionary:
	return {"kind": "sweep", "f": from, "to": to, "at": at, "len": length, "vol": volume}

func _noise(at: float, length: float, volume: float) -> Dictionary:
	return {"kind": "noise", "at": at, "len": length, "vol": volume}

func _bleat(at: float, length: float, volume: float) -> Dictionary:
	return {"kind": "bleat", "f": 330.0, "at": at, "len": length, "vol": volume}

func _fanfare() -> Array:
	var parts := []
	var run := [2, 4, 5, 7, 5, 7, 8, 9]
	for i in run.size():
		parts.append(_note(SCALE[run[i]], i * 0.16, 0.5, 0.34))
	for n in [2, 4, 5, 7]:
		parts.append(_note(SCALE[n], 1.4, 1.3, 0.22))
	parts.append(_bell(1567.98, 1.42, 0.14))
	parts.append(_bell(2093.0, 1.66, 0.1))
	return parts

func _wave(parts: Array, seconds: float) -> AudioStreamWAV:
	var total := int(seconds * RATE)
	var buffer := PackedFloat32Array()
	buffer.resize(total)
	for part in parts:
		var start := int(part.at * RATE)
		var count := int(part.len * RATE)
		var phase := 0.0
		var smooth := 0.0
		for i in count:
			var t := float(i) / RATE
			var x: float = t / part.len
			var v := 0.0
			match part.kind:
				"note":
					var env: float = minf(1.0, t * 220.0) * exp(-t * 5.5 / part.len)
					v = (sin(TAU * part.f * t) + sin(TAU * part.f * 3.0 * t) * part.shimmer * exp(-t * 18.0)) * env
				"bell":
					var env := minf(1.0, t * 400.0) * exp(-t * 7.0)
					v = (sin(TAU * part.f * t) + 0.6 * sin(TAU * part.f * 2.41 * t)) * 0.7 * env
				"sweep":
					phase += TAU * lerpf(part.f, part.to, x) / RATE
					v = sin(phase) * sin(x * PI)
				"noise":
					smooth = lerpf(smooth, _rng.randf_range(-1.0, 1.0), 0.45)
					v = smooth * sin(x * PI) * exp(-x * 2.0)
				"bleat":
					phase += TAU * part.f * (1.0 + 0.06 * sin(TAU * 9.0 * t)) / RATE
					v = (sin(phase) + 0.5 * sin(phase * 2.0) + 0.35 * sin(phase * 3.0)) * 0.55 * sin(x * PI) * (0.75 + 0.25 * sin(TAU * 11.0 * t))
			var at := (start + i) % total
			buffer[at] += v * part.vol
	var bytes := PackedByteArray()
	bytes.resize((total + GUARD) * 2)
	for i in total + GUARD:
		# The mixer reads a little past the end (and past a loop point) when it interpolates.
		# Without these spare samples it can run off the buffer and crash the town.
		bytes.encode_s16(i * 2, int(clampf(buffer[i % total], -1.0, 1.0) * 32000.0))
	var stream := AudioStreamWAV.new()
	stream.format = AudioStreamWAV.FORMAT_16_BITS
	stream.mix_rate = RATE
	stream.data = bytes
	return stream
