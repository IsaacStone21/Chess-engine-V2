package PI;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.fazecast.jSerialComm.SerialPort;



public class TeensyLink {

    public static void main(String[] args) throws IOException {

        TeensyLink teensy = new TeensyLink("COM5");

        System.out.println(teensy.ping("GreenLight"));

        teensy.close();
    }


    //how long to wait for each reply before giving up
    private static final long quickTimeoutMillis = 1000;
    private static final long gantryTimeoutMillis = 60000;
    //zero() homes at about 20 mm/s (one 0.02 mm step per ms), and the farthest the gantry can be from home is
    //about 430 mm in y and 580 mm in x (the white graveyard), so a full home is about 50 s at worst
    private static final long homingTimeoutMillis = 90000;

    private String teensyName;
    private SerialPort port;

    public TeensyLink(String teensyName) throws IOException {
        this.teensyName = teensyName;
        init();
    }

    private void init() throws IOException {

        port = SerialPort.getCommPort(teensyName);

        if (!port.openPort()) {
            throw new IOException("Couldn't open port: " + teensyName);
        }

        //readBytes waits up to 100 ms for a byte instead of returning straight away
        port.setComPortTimeouts(SerialPort.TIMEOUT_READ_SEMI_BLOCKING, 100, 0);
        discardInput();
    }


    public void close() {
        port.closePort();
    }


    //throws away anything already received, like a reply that arrived after an earlier command timed out,
    //so it can't be mistaken for the reply to the next one
    private void discardInput() {
        int available;
        while ((available = port.bytesAvailable()) > 0) {
            port.readBytes(new byte[available], available);
        }
    }


    private String sendCommand(String[] args, long timeoutMillis) throws IOException {
        discardInput();

        String command = String.join(" ", args) + '\n';

        byte[] bytes = command.getBytes(StandardCharsets.US_ASCII);

        int bytesSent = port.writeBytes(bytes, bytes.length);

        if(bytesSent != bytes.length) {
            throw new IOException("Error sending command: " + command.strip());
        }

        return readLine(timeoutMillis, command.strip());
    }


    //one line from the Teensy, without the \r\n that Serial.println adds
    private String readLine(long timeoutMillis, String command) throws IOException {
        StringBuilder line = new StringBuilder();
        byte[] buffer = new byte[1];
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while (System.currentTimeMillis() < deadline) {
            int read = port.readBytes(buffer, 1);

            if(read < 0) {
                throw new IOException("Lost the connection to the Teensy");
            }
            if(read == 0) {
                continue;
            }

            char c = (char) buffer[0];
            if(c == '\n') {
                return line.toString();
            }
            if(c != '\r') {
                line.append(c);
            }
        }

        throw new IOException("No reply to '" + command + "' within " + timeoutMillis + " ms");
    }


    public String ping(String token) throws IOException {

        String[] args = {"PING", token};
        return sendCommand(args, quickTimeoutMillis);
    }


    //always 64 characters of W, B or E; anything else (like ERR) throws, so callers can index into it safely
    public String scan() throws IOException {
        String[] args = {"SCAN"};
        String reply = sendCommand(args, quickTimeoutMillis);

        if(!reply.matches("[WBE]{64}")) {
            throw new IOException("Bad SCAN reply: '" + reply + "'");
        }

        return reply;
    }

    public String initialize() throws IOException {
        String[] args = {"INIT"};
        return sendCommand(args, homingTimeoutMillis);
    }

    public String move(String[] args) throws IOException {
        String[] args2 = new String[args.length + 1];
        args2[0] = "MOVE";
        for(int i = 1; i < args2.length; i++) {
            args2[i] = args[i - 1];
        }

        return sendCommand(args2, gantryTimeoutMillis);
    }

    public static void listPorts() {
        SerialPort[] ports = SerialPort.getCommPorts();

        for(int i = 0; i < ports.length; i++) {
            System.out.print(ports[i].getDescriptivePortName() + ": ");
            System.out.println(ports[i].getSystemPortName());
        }
    }

}
