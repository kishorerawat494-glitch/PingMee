package com.pingmee.app.feature.voice;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class ProviderTurnAudioGateTest {
    private static ProviderTurnAudioGate.Call create(String id){
        return new ProviderTurnAudioGate.Call(id,"create_tasks");
    }

    @Test public void noToolAudioIsHeldUntilClassified(){
        var gate=new ProviderTurnAudioGate();
        byte[] audio={1,2};
        gate.stage(audio);
        assertArrayEquals(new byte[]{1,2},gate.complete(true).pcm().get(0));
        byte[] unsolicited={3,4};gate.stage(unsolicited);
        assertTrue(gate.complete(false).pcm().isEmpty());
        assertArrayEquals(new byte[2],unsolicited);
    }

    @Test public void discardsPreCallAndPendingPcmAndRequiresMatchingReceipt(){
        var gate=new ProviderTurnAudioGate();
        byte[] preCall={1,2};gate.stage(preCall);
        assertTrue(gate.register(List.of(create("a"))));
        assertArrayEquals(new byte[2],preCall);
        byte[] pending={3,4};gate.stage(pending);
        assertArrayEquals(new byte[2],pending);
        assertFalse(gate.sent(gate.generation(),"not-a","create_tasks","committed","exact_scheduled"));
        assertFalse(gate.sent(gate.generation(),"a","ask_clarification","awaiting_user",null));
        assertTrue(gate.sent(gate.generation(),"a","create_tasks","committed","schedule_pending"));
        byte[] valid={7,8};gate.stage(valid);
        assertSame(valid,gate.complete(false).pcm().get(0));
    }

    @Test public void onlyReleasesAudioAfterEveryOutstandingReceipt(){
        var gate=new ProviderTurnAudioGate();
        assertTrue(gate.register(List.of(create("a"),create("b"))));
        assertTrue(gate.sent(gate.generation(),"a","create_tasks","committed","exact_scheduled"));
        byte[] speculative={1,8};gate.stage(speculative);
        assertArrayEquals(new byte[2],speculative);
        assertTrue(gate.sent(gate.generation(),"b","create_tasks","duplicate",null));
        byte[] verified={7,8};gate.stage(verified);
        assertSame(verified,gate.complete(true).pcm().get(0));
    }

    @Test public void chainedToolInvalidatesAudioFromBeforeItsReceipt(){
        var gate=new ProviderTurnAudioGate();
        assertTrue(gate.register(List.of(create("a"))));
        assertTrue(gate.sent(gate.generation(),"a","create_tasks","committed","exact_scheduled"));
        byte[] onceSafe={3,4};gate.stage(onceSafe);
        assertTrue(gate.register(List.of(create("b"))));
        assertArrayEquals(new byte[2],onceSafe);
        assertTrue(gate.sent(gate.generation(),"b","create_tasks","needs_review",null));
        byte[] resulting={5,6};gate.stage(resulting);
        assertSame(resulting,gate.complete(true).pcm().get(0));
    }

    @Test public void clarificationHasItsOwnNonMutationReceipt(){
        var gate=new ProviderTurnAudioGate();
        assertTrue(gate.register(List.of(new ProviderTurnAudioGate.Call("a","ask_clarification"))));
        assertTrue(gate.sent(gate.generation(),"a","ask_clarification","awaiting_user",null));
        byte[] spoken={3,4};gate.stage(spoken);
        assertSame(spoken,gate.complete(false).pcm().get(0));
    }

    @Test public void closingIncompleteOrInvalidTurnCannotAuthorizeLaterAudio(){
        var gate=new ProviderTurnAudioGate();
        assertTrue(gate.register(List.of(create("a"))));
        long old=gate.generation();
        assertTrue(gate.complete(true).incomplete());
        assertFalse(gate.sent(old,"a","create_tasks","committed","exact_scheduled"));
        assertTrue(gate.register(List.of(create("a"))));
        assertFalse(gate.sent(gate.generation(),"a","create_tasks","committed",null));
        gate.stage(new byte[]{1,2});
        assertTrue(gate.complete(true).pcm().isEmpty());
    }

    @Test public void interruptionDropsTailAndLateReceiptAndClearsAtBoundary(){
        var gate=new ProviderTurnAudioGate();
        assertTrue(gate.register(List.of(create("a"))));
        long old=gate.generation();
        gate.interrupt();
        assertFalse(gate.sent(old,"a","create_tasks","rejected",null));
        byte[] tail={1,2};gate.stage(tail);
        assertArrayEquals(new byte[2],tail);
        assertTrue(gate.complete(true).pcm().isEmpty());
        byte[] next={3,4};gate.stage(next);
        assertSame(next,gate.complete(true).pcm().get(0));
    }

    @Test public void overflowDropsWholeTurnRatherThanPlayingPartialWords(){
        var gate=new ProviderTurnAudioGate();
        byte[] initial={1,2};gate.stage(initial);
        gate.stage(new byte[ProviderTurnAudioGate.MAX_BYTES]);
        assertArrayEquals(new byte[2],initial);
        assertTrue(gate.complete(true).pcm().isEmpty());
    }

    @Test public void playbackBufferAdmitsVerifiedTurnAtomically(){
        var buffer=new VoicePlaybackBuffer();
        assertFalse(buffer.offerTurn(List.of(new byte[2],new byte[3]),0,null));
        assertNull(buffer.poll(500));
        Runnable delivered=()->{};
        assertTrue(buffer.offerTurn(List.of(new byte[2],new byte[2]),100,delivered));
        assertEquals(VoicePlaybackBuffer.Kind.AUDIO,buffer.poll(100).kind());
        assertEquals(VoicePlaybackBuffer.Kind.AUDIO,buffer.poll(100).kind());
        assertSame(delivered,buffer.poll(100).delivered());
    }
}
