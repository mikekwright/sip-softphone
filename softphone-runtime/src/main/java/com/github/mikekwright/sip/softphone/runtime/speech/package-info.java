/**
 * Speech backends behind replaceable interfaces (specs 006 and 007): a {@link
 * com.github.mikekwright.sip.softphone.runtime.speech.Transcriber} turns the remote party's audio
 * into transcript segments, a {@link com.github.mikekwright.sip.softphone.runtime.speech.SpeechSynthesizer}
 * turns injected text into audio. Both work on 8 kHz mono PCM.
 */
package com.github.mikekwright.sip.softphone.runtime.speech;
