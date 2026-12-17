package minecrafttransportsimulator.sound;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;

import net.sourceforge.jaad.adts.ADTSDemultiplexer;
import net.sourceforge.jaad.aac.Decoder;
import net.sourceforge.jaad.SampleBuffer;

/**
 * Decoder class for AAC audio files. Reads data into ShortBuffers when called.
 * Uses JAAD library (com.tianscar.javasound:jaad) for AAC decoding.
 *
 * AI-assisted
 *
 * @author ff_66theone
 */
public class AACDecoder implements IStreamDecoder {
    /**
     * Raw input stream for data.
     **/
    private final InputStream dataSourceStream;

    /**
     * Decoder for AAC audio data using JAAD library.
     **/
    private ADTSDemultiplexer demultiplexer;
    private Decoder decoder;

    private int sampleRate = 0;
    private boolean stereo = false, eof = false;

    public AACDecoder(InputStream dataSourceStream) {
        this.dataSourceStream = dataSourceStream;

        // Prepare demultiplexer for AAC stream
        // JAAD can handle both file paths and InputStreams
        try {
            demultiplexer = new ADTSDemultiplexer(this.dataSourceStream);
            demultiplexer.readNextFrame();
            decoder = Decoder.create(demultiplexer.getDecoderInfo());
            stereo = demultiplexer.getChannelCount() == 2;
            sampleRate = demultiplexer.getSampleFrequency() * 2;
        } catch (Exception e) {
            e.printStackTrace();
            eof = true;
        }

        decodedDataBuffer = ByteBuffer.allocateDirect(BUFFER_SIZE).order(ByteOrder.nativeOrder());
    }

    @Override
    public ByteBuffer readBlock() {
        //If we have closed the stream from the last read, return null.
        if (eof) {
            return null;
        }
        SampleBuffer buf = new SampleBuffer();
        buf.setBigEndian(ByteOrder.nativeOrder().equals(ByteOrder.BIG_ENDIAN));

        decodedDataBuffer.clear();
        int samplesRead = 0;
        
        try {
            while(samplesRead < MAX_READ_SIZE) {
                decoder.decodeFrame(demultiplexer.readNextFrame(), buf);
                samplesRead += buf.getData().length;
                decodedDataBuffer.put(buf.getData());
            }
        } catch (Exception e) {
            e.printStackTrace();
            eof = true;
            return null;
        }

        int position = decodedDataBuffer.position();
        
        //Rewind the decoded data buffer, set the limit based on the samples read, and return.
        decodedDataBuffer.rewind();
        decodedDataBuffer.limit(position);
        
        if(stereo) {
            return IStreamDecoder.stereoToMono(decodedDataBuffer);
        } else {
            return decodedDataBuffer;
        }
    }

    private ByteBuffer decodedDataBuffer;

    @Override
    public void stop() {
        try {
            dataSourceStream.close();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public int getSampleRate() {
        // JAAD returns sample rate from the decoded audio format
        return this.sampleRate;
    }
}
