module com.caredesk.caredeskdesktop {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.net.http;
    requires java.desktop;
    requires openpnp.capture.java;
    requires com.fasterxml.jackson.databind;
    requires com.fasterxml.jackson.datatype.jsr310;
    requires atlantafx.base;
    requires io.grpc;
    requires io.grpc.netty;
    requires io.grpc.stub;
    requires io.grpc.protobuf;
    requires com.google.protobuf;
    requires com.google.common;
    requires com.google.common.util.concurrent.internal;
    requires io.netty.codec.http2;
    requires io.netty.handler.proxy;
    requires io.netty.transport.unix.common;

    opens com.caredesk.caredeskdesktop to javafx.fxml;
    opens com.caredesk.caredeskdesktop.api to com.fasterxml.jackson.databind;

    exports com.caredesk.caredeskdesktop;
}
