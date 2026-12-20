# Let Linux programs use the phone's microphone

Status: proposal for discussion.

A Linux browser can play the other side of a call, but the person on the
other end can't hear you. A recorder, a tuner and a speech recognition
tool all need the same thing, a microphone they can open through the
usual Linux sound API.

On Omalauncher 2.1.0, `pactl list short sources` on the phone showed only
`android.monitor`. That source carries whatever Linux plays. Dictation
can put words into a text field, but these programs need the audio itself.

## What the user controls

- Leave microphone sharing off by default. Let the user start it from
  Linux settings and ask for Android microphone permission if needed.
  Permission already granted for dictation should never start sharing.
- Explain that **any program in this Linux session** could listen while
  sharing is on. Show when sharing is enabled and give the user a way
  to stop it without finding the program that opened the microphone.
- Stop capture and remove the input when sharing ends, permission is
  lost or Linux stops. Start the next session with sharing off.

## One way to build it

Keep the existing playback path in `AudioBridge.kt`. In the other direction,
use Android's `AudioRecord` to feed mono PCM through a separate private
pipe to PulseAudio's `module-pipe-source`. Offer it as the default input
while sharing, keeping the playback monitor available by name. Restore
the previous input when sharing ends.

Before implementing, decide when capture should pause if the launcher
leaves the foreground or its own voice feature needs the microphone.
Avoid keeping the microphone open when no Linux program is recording.

## How to check it on a phone

1. With sharing off, deny the permission request. Check that playback
   still works and Linux gets no microphone audio.
2. Enable sharing and check that a new input appears in
   `pactl list short sources`. With playback silent, record a phrase
   with `parecord`, stop recording and play it back with `paplay`.
3. Try a two-way call in a Linux browser. Stop sharing during the call
   and check that the other end stops hearing you while playback continues.
4. Revoke permission during recording, then restart Linux. Check that
   capture has stopped and sharing stays off.
