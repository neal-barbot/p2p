import { Agent } from "@mariozechner/pi-agent-core";
import { getModel } from "@mariozechner/pi-ai";
import { AgentInterface, ArtifactsPanel } from "@mariozechner/pi-web-ui";

export class P2pAgentAdapter {
  private readonly agent = new Agent({
    initialState: {
      systemPrompt: "Pin2Pin Workspace conversation is controlled by the Spring adapter.",
      model: getModel("openai", "gpt-4o-mini"),
      thinkingLevel: "off",
      messages: [],
      tools: [],
    },
    streamFn: async () => {
      throw new Error("Pin2Pin streaming is not enabled in this implementation slice.");
    },
  });
  private readonly conversation = this.buildConversation();

  createConversation(): AgentInterface {
    return this.conversation;
  }

  private buildConversation(): AgentInterface {
    const component = new AgentInterface();
    component.session = this.agent;
    component.enableAttachments = false;
    component.enableModelSelector = false;
    component.enableThinkingSelector = false;
    component.onApiKeyRequired = async () => false;
    component.setAttribute("aria-label", "Pi conversation");
    return component;
  }

  createArtifactsPanel(): ArtifactsPanel {
    const panel = new ArtifactsPanel();
    panel.agent = this.agent;
    panel.setAttribute("aria-label", "Pi artifacts panel");
    return panel;
  }
}
