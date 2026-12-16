package io.github.kry4onok.mediahub.runtime

import io.grpc.BindableService
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import java.util.concurrent.TimeUnit

fun startGrpc(
    context: ServiceContext,
    vararg services: BindableService,
) {
    val builder =
        NettyServerBuilder
            .forPort(context.config.grpcPort)
            .maxInboundMessageSize(64 * 1024)
            .intercept(GrpcServiceAuth(context.config.serviceToken))
    services.forEach { builder.addService(it) }
    val server = builder.build().start()
    context.track(
        AutoCloseable {
            server.shutdown()
            if (!server.awaitTermination(1, TimeUnit.SECONDS)) server.shutdownNow()
        },
    )
}

fun grpcChannel(
    context: ServiceContext,
    target: String,
): ManagedChannel {
    val channel =
        ManagedChannelBuilder
            .forTarget(target)
            .usePlaintext()
            .disableRetry()
            .maxInboundMessageSize(64 * 1024)
            .build()
    context.track(
        AutoCloseable {
            channel.shutdown()
            if (!channel.awaitTermination(1, TimeUnit.SECONDS)) channel.shutdownNow()
        },
    )
    return channel
}
