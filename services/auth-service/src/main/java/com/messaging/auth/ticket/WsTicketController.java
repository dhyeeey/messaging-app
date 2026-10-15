package com.messaging.auth.ticket;

import com.messaging.common.security.CurrentUser;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class WsTicketController {

    private final WsTicketService tickets;

    WsTicketController(WsTicketService tickets) {
        this.tickets = tickets;
    }

    @PostMapping("/auth/ws-ticket")
    WsTicketService.WsTicket issue(CurrentUser user) {
        return tickets.issue(user);
    }
}
