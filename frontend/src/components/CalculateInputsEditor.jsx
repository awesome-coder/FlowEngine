import { InputNumber, Select, Tag, Typography } from 'antd';

const { Text } = Typography;

const OPERATORS = [
    { value: '+', label: '+' },
    { value: '-', label: '−' },
    { value: '*', label: '×' },
    { value: '/', label: '÷' },
];

const LETTERS = ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h'];

function normalizeSpec(spec) {
    const source = spec && typeof spec === 'object' ? spec : {};
    const coefficient = source.coefficient == null ? 1 : Number(source.coefficient);
    return {
        operator: source.operator ?? '+',
        coefficient: Number.isFinite(coefficient) ? coefficient : 1,
    };
}

export function CalculateInputsEditor({ node, definition, onChange }) {
    const inputCount = Math.max(0, node.inputCount ?? definition.inputs);
    const raw = Array.isArray(node.config?.inputs) ? node.config.inputs : [];
    const rows = Array.from({ length: inputCount }, (_, index) => normalizeSpec(raw[index]));

    const update = (index, patch) => {
        onChange('inputs', rows.map((row, rowIndex) => ({
            operator: rowIndex === index ? patch.operator ?? row.operator : row.operator,
            coefficient: rowIndex === index ? patch.coefficient ?? row.coefficient : row.coefficient,
        })));
    };

    const preview = rows.map((row, index) => {
        const variable = LETTERS[index] ?? `input${index + 1}`;
        const coefficient = row.coefficient;
        const magnitude = Math.abs(coefficient);
        const term = magnitude === 1 ? variable : `${magnitude}${variable}`;
        if (index === 0)
            return coefficient < 0 ? `-${term}` : term;
        const operator = OPERATORS.find((op) => op.value === row.operator)?.label ?? row.operator;
        if (coefficient < 0 && (row.operator === '+' || row.operator === '-')) {
            return `${row.operator === '+' ? '−' : '+'} ${term}`;
        }
        return `${operator} ${coefficient < 0 ? `-${term}` : term}`;
    }).join(' ');

    return (<div className="calc-inputs">
      <div className="calc-inputs-head">
        <span>Inputs</span>
        <Text type="secondary">Each input is multiplied by its coefficient before applying its operator.</Text>
      </div>
      <div className="calc-rows">
        {rows.map((row, index) => (<div key={index} className="calc-row">
            <Tag color={index === 0 ? 'blue' : 'default'} variant="filled">{index + 1}</Tag>
            {index === 0
                ? <span className="calc-op">=</span>
                : <Select className="calc-operator" size="small" value={row.operator} options={OPERATORS} onChange={(operator) => update(index, { operator })} aria-label={`Operator for input ${index + 1}`}/>}
            <InputNumber
              className="calc-coefficient"
              size="small"
              value={row.coefficient}
              step={0.1}
              onChange={(coefficient) => update(index, { coefficient: coefficient ?? 1 })}
              aria-label={`Coefficient for input ${index + 1}`}
            />
            <span className="calc-times">×</span>
            <span className="calc-message-hint">{`input: 第 ${index + 1} 个节点，输出：msg.${node.config?.property || 'payload'}`}</span>
          </div>))}
      </div>
      <div className="calc-preview">
        <Text type="secondary">Formula</Text>
        <code>{preview}</code>
      </div>
    </div>);
}
