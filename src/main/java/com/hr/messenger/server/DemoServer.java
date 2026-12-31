package com.hr.messenger.server;

public class DemoServer {
    public static void main(String[] a) throws Exception {
        new ChatServer(5555, new InMemoryUserDao(), new InMemoryMessageDao()).start();
    }
}